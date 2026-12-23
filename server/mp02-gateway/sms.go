// SMS backup: the phone may add its SMS here, nothing more. There is deliberately no way to read them back over
// this (publicly reachable) API; the owner reads them on the page of the Home Assistant app, which opens the files.
//
//	sms.jsonl        one message per line, append only
//	sms-namen.json   number -> contact name, as last reported by the phone
//	sms-abgleich     empty; its time is the last successful call (the phone calls regularly, also without news)
package main

import (
	"bufio"
	"bytes"
	"crypto/sha256"
	"encoding/json"
	"errors"
	"io/fs"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"sync"
)

const (
	smsMaxBody  = 4 << 20
	smsMaxBatch = 1000
	smsMaxText  = 20000
	smsMaxFile  = 256 << 20
)

type sms struct {
	Addr string `json:"a"`
	Date int64  `json:"d"`           // ms since 1970
	Type int    `json:"t"`           // 1 received, 2 sent
	Body string `json:"b"`           // empty if Code
	Code bool   `json:"c,omitempty"` // contains a one-time code; its text stays on the phone
}

func (m sms) key() [32]byte {
	return sha256.Sum256([]byte(m.Addr + "\x00" + strconv.FormatInt(m.Date, 10) + "\x00" + strconv.Itoa(m.Type) + "\x00" + m.Body))
}

type smsStore struct {
	mu   sync.Mutex
	dir  string
	seen map[[32]byte]bool // nil = not loaded yet
	size int64
}

func (s *smsStore) file() string  { return filepath.Join(s.dir, "sms.jsonl") }
func (s *smsStore) names() string { return filepath.Join(s.dir, "sms-namen.json") }

func (s *smsStore) load() error {
	if s.seen != nil {
		return nil
	}
	seen := map[[32]byte]bool{}
	b, err := os.ReadFile(s.file())
	if err != nil && !errors.Is(err, fs.ErrNotExist) {
		return err
	}
	if n := len(b); n > 0 && b[n-1] != '\n' { // a power cut left half a line: drop it, the phone sends it again
		b = b[:bytes.LastIndexByte(b, '\n')+1]
		if err := os.Truncate(s.file(), int64(len(b))); err != nil {
			return err
		}
	}
	sc := bufio.NewScanner(bytes.NewReader(b))
	sc.Buffer(nil, 1<<20)
	for sc.Scan() {
		var m sms
		if json.Unmarshal(sc.Bytes(), &m) == nil {
			seen[m.key()] = true
		}
	}
	if sc.Err() != nil {
		return sc.Err()
	}
	s.seen, s.size = seen, int64(len(b))
	return nil
}

var errFull = errors.New("sms store is full")

// add appends what is not there yet and returns how many were new.
func (s *smsStore) add(l []sms) (int, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if err := s.load(); err != nil {
		return 0, err
	}
	var buf bytes.Buffer
	var fresh [][32]byte
	batch := map[[32]byte]bool{}
	for _, m := range l {
		k := m.key()
		if s.seen[k] || batch[k] {
			continue
		}
		b, _ := json.Marshal(m)
		buf.Write(append(b, '\n'))
		fresh = append(fresh, k)
		batch[k] = true
	}
	if len(fresh) == 0 {
		return 0, nil
	}
	if s.size+int64(buf.Len()) > smsMaxFile {
		return 0, errFull
	}
	f, err := os.OpenFile(s.file(), os.O_APPEND|os.O_CREATE|os.O_WRONLY, 0o600)
	if err != nil {
		return 0, err
	}
	_, err = f.Write(buf.Bytes())
	if err == nil {
		err = f.Sync()
	}
	if e := f.Close(); err == nil {
		err = e
	}
	if err != nil {
		s.seen = nil // read again: part of it may have been written
		return 0, err
	}
	for _, k := range fresh {
		s.seen[k] = true
	}
	s.size += int64(buf.Len())
	return len(fresh), nil
}

// setNames merges the names; an empty name removes the entry (contact deleted).
func (s *smsStore) setNames(n map[string]string) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	all := map[string]string{}
	if b, err := os.ReadFile(s.names()); err == nil {
		_ = json.Unmarshal(b, &all)
	}
	for k, v := range n {
		if v == "" {
			delete(all, k)
		} else {
			all[k] = v
		}
	}
	b, _ := json.Marshal(all)
	tmp := s.names() + ".neu"
	if err := os.WriteFile(tmp, b, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, s.names())
}

func (g *gateway) hSMS(w http.ResponseWriter, r *http.Request) {
	var in struct {
		SMS   []sms             `json:"sms"`
		Names map[string]string `json:"namen"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, smsMaxBody)).Decode(&in); err != nil {
		writeErr(w, 400, "unreadable")
		return
	}
	if len(in.SMS) > smsMaxBatch || len(in.Names) > 20000 {
		writeErr(w, 413, "too many at once")
		return
	}
	for i, m := range in.SMS {
		if m.Addr == "" || len(m.Addr) > 200 || m.Date <= 0 || (m.Type != 1 && m.Type != 2) || len(m.Body) > smsMaxText {
			writeErr(w, 400, "invalid message")
			return
		}
		if m.Code {
			in.SMS[i].Body = "" // never store it, whatever the phone sent
		}
	}
	for k, v := range in.Names {
		if len(k) > 200 || len(v) > 500 {
			writeErr(w, 400, "invalid name")
			return
		}
	}
	n, err := g.sms.add(in.SMS)
	if err == nil && len(in.Names) > 0 {
		err = g.sms.setNames(in.Names)
	}
	if err == nil {
		err = os.WriteFile(filepath.Join(g.sms.dir, "sms-abgleich"), nil, 0o600)
	}
	if err != nil {
		g.log.Err(err).Msg("sms not stored")
		code := 500
		if errors.Is(err, errFull) {
			code = 507
		}
		writeErr(w, code, "not stored")
		return
	}
	g.log.Info().Int("new", n).Int("sent", len(in.SMS)).Msg("sms stored") // counts only, no numbers or texts
	writeJSON(w, 200, map[string]any{"ok": true, "neu": n})
}

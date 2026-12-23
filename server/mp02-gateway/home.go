// Presence: the phone says "home" or "not home", nothing else. Like the SMS there is no call to read it back; the
// Home Assistant app reads zuhause.json and passes it on.
package main

import (
	"encoding/json"
	"net/http"
	"os"
	"path/filepath"
	"sync"
	"time"
)

type homeState struct {
	Home bool  `json:"zuhause"`
	Time int64 `json:"zeit"` // ms since 1970, clock of this computer
}

var homeMu sync.Mutex

func (g *gateway) hHome(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Home *bool `json:"zuhause"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 4<<10)).Decode(&in); err != nil || in.Home == nil {
		writeErr(w, 400, "unreadable")
		return
	}
	homeMu.Lock()
	defer homeMu.Unlock()
	file := filepath.Join(g.cfg.DataDir, "zuhause.json")
	b, _ := json.Marshal(homeState{*in.Home, time.Now().UnixMilli()})
	err := os.WriteFile(file+".neu", b, 0o600)
	if err == nil {
		err = os.Rename(file+".neu", file)
	}
	if err != nil {
		g.log.Err(err).Msg("presence not stored")
		writeErr(w, 500, "not stored")
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true})
}

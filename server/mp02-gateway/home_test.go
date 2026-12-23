package main

import (
	"encoding/json"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestHome(t *testing.T) {
	d := t.TempDir()
	g := &gateway{cfg: config{DataDir: d}}
	for _, c := range []struct {
		body string
		code int
		home bool // what is stored afterwards
	}{{`{"zuhause":true}`, 200, true}, {`{}`, 400, true}, {`x`, 400, true}, {`{"zuhause":false}`, 200, false}} {
		w := httptest.NewRecorder()
		g.hHome(w, httptest.NewRequest("POST", "/v1/zuhause", strings.NewReader(c.body)))
		var s homeState
		b, _ := os.ReadFile(filepath.Join(d, "zuhause.json"))
		if err := json.Unmarshal(b, &s); err != nil || w.Code != c.code || s.Home != c.home || s.Time == 0 {
			t.Fatal(c.body, w.Code, string(b), err)
		}
	}
	// only with a phone token
	w := httptest.NewRecorder()
	g.routes().ServeHTTP(w, httptest.NewRequest("POST", "/v1/zuhause", strings.NewReader(`{"zuhause":true}`)))
	if w.Code != 401 {
		t.Fatal(w.Code)
	}
}

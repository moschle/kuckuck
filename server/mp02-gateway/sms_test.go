package main

import (
	"net/http/httptest"
	"os"
	"strings"
	"testing"
)

func post(g *gateway, body string) int {
	w := httptest.NewRecorder()
	g.hSMS(w, httptest.NewRequest("POST", "/v1/sms", strings.NewReader(body)))
	return w.Code
}

func TestSMS(t *testing.T) {
	d := t.TempDir()
	g := &gateway{sms: smsStore{dir: d}}
	a := `{"sms":[{"a":"+491","d":5,"t":1,"b":"hallo"},{"a":"Bank","d":6,"t":1,"b":"TAN 123456","c":true}],"namen":{"+491":"Anna","+492":"Bert"}}`
	for i := 0; i < 2; i++ { // the second time everything is known
		if c := post(g, a); c != 200 {
			t.Fatal(c)
		}
	}
	f, _ := os.OpenFile(d+"/sms.jsonl", os.O_APPEND|os.O_WRONLY, 0)
	_, _ = f.WriteString(`{"a":"+49`) // power cut
	_ = f.Close()
	g = &gateway{sms: smsStore{dir: d}}
	if c := post(g, `{"sms":[{"a":"+491","d":5,"t":1,"b":"hallo"},{"a":"+491","d":7,"t":2,"b":"ja"}],"namen":{"+492":""}}`); c != 200 {
		t.Fatal(c)
	}
	b, _ := os.ReadFile(d + "/sms.jsonl")
	if s := string(b); strings.Count(s, "\n") != 3 || strings.Contains(s, "123456") || !strings.HasSuffix(s, "\"ja\"}\n") {
		t.Fatal(s)
	}
	n, _ := os.ReadFile(d + "/sms-namen.json")
	if string(n) != `{"+491":"Anna"}` {
		t.Fatal(string(n))
	}
	for _, x := range []string{`{`, `{"sms":[{"a":"","d":1,"t":1}]}`, `{"sms":[{"a":"x","d":1,"t":5}]}`} {
		if c := post(g, x); c != 400 {
			t.Fatal(x, c)
		}
	}
}

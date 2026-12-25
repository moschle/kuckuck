<?php
// MP02-Schnittstelle auf netcup: Listen und Claude-Hilfe.
// Daten liegen ausserhalb des Webordners in /automat/mp02. Zugriff nur mit Token (Kopfzeile X-Token).
// Ohne Anthropic-Schluessel antwortet „Frage“ mit einer Platzhalter-Antwort (kostenloser Test der ganzen Kette).
declare(strict_types=1);
header('Content-Type: application/json; charset=utf-8');
// Webserver sieht den vollen Pfad, SSH nur den Chroot: Datenordner relativ zum Webordner bestimmen
define('DIR', dirname(__DIR__, 3) . '/automat/mp02');

function fail(int $code, string $msg): never { http_response_code($code); echo json_encode(['fehler' => $msg]); exit; }

$token = trim((string)@file_get_contents(DIR . '/token'));
$given = $_SERVER['HTTP_X_TOKEN'] ?? ($_POST['token'] ?? '');
if ($token === '' || !hash_equals($token, (string)$given)) fail(403, 'Zugang verweigert');

function load(): array {
    $f = DIR . '/listen.json';
    $d = is_file($f) ? json_decode((string)file_get_contents($f), true) : null;
    return is_array($d) ? $d : ['Einkauf' => [], 'Erledigen' => []];
}
function save(array $d): void {
    $tmp = DIR . '/listen.tmp';
    file_put_contents($tmp, json_encode($d, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT), LOCK_EX);
    rename($tmp, DIR . '/listen.json');
}
function add(array &$d, string $liste, string $t): void {
    $liste = trim($liste) ?: 'Einkauf';
    $t = trim($t);
    if ($t === '') return;
    foreach ($d[$liste] ?? [] as $it) if (mb_strtolower($it['t']) === mb_strtolower($t) && !$it['done']) return;
    $d[$liste][] = ['t' => $t, 'done' => false];
}

$a = $_REQUEST['a'] ?? '';
$d = load();

switch ($a) {
    case 'listen':
        $out = [];
        foreach ($d as $name => $items) $out[] = ['name' => $name, 'items' => $items];
        echo json_encode(['listen' => $out], JSON_UNESCAPED_UNICODE);
        break;
    case 'add':
        add($d, (string)($_POST['liste'] ?? ''), (string)($_POST['t'] ?? ''));
        save($d); echo json_encode(['ok' => true]);
        break;
    case 'toggle':
        // Eintrag ueber Text und erwarteten Zustand finden, nicht nur ueber die Position: Positionen verschieben sich
        // durch "aufraeumen" oder Aenderungen von anderen Geraeten. Ohne t (alte App) gilt weiter die Position.
        $l = (string)($_POST['liste'] ?? ''); $i = (int)($_POST['i'] ?? -1);
        if (isset($_POST['t'])) {
            $t = (string)$_POST['t']; $war = ($_POST['done'] ?? '0') === '1';
            if (!(isset($d[$l][$i]) && $d[$l][$i]['t'] === $t && (bool)$d[$l][$i]['done'] === $war)) {
                $i = -1;
                foreach ($d[$l] ?? [] as $j => $it) if ($it['t'] === $t && (bool)$it['done'] === $war) { $i = $j; break; }
            }
            if ($i >= 0 && isset($d[$l][$i])) { $d[$l][$i]['done'] = !$war; save($d); } // veraltet (schon umgeschaltet/entfernt): nichts tun
        } elseif (isset($d[$l][$i])) { $d[$l][$i]['done'] = !$d[$l][$i]['done']; save($d); }
        echo json_encode(['ok' => true]);
        break;
    case 'aufraeumen':
        $l = (string)($_POST['liste'] ?? '');
        if (isset($d[$l])) { $d[$l] = array_values(array_filter($d[$l], fn($x) => !$x['done'])); save($d); }
        echo json_encode(['ok' => true]);
        break;
    // Tickets (PDF oder Bild): der Server findet sie in den Mails, sobald die App „Tickets“ fragt; die App holt sie dann ab.
    case 'ticket_liste':
        $post = postfach();
        $out = [];
        foreach (tickets() as $f) $out[] = ['name' => basename($f), 'summe' => sha1_file($f)];
        echo json_encode(['tickets' => $out, 'postfach' => $post, 'bahn_nummer' => bahnnummer()], JSON_UNESCAPED_UNICODE);
        break;
    case 'ticket_holen':
        $f = DIR . '/tickets/' . ticketname($_GET['name'] ?? '');
        if (!is_file($f)) fail(404, 'Ticket nicht da');
        header('Content-Type: application/octet-stream');
        header('Cache-Control: no-store');
        readfile($f);
        break;
    case 'frage':
        echo json_encode(['antwort' => frage((string)($_POST['q'] ?? ''), $d)], JSON_UNESCAPED_UNICODE);
        break;
    default:
        fail(400, 'Unbekannte Aktion');
}

/** Nur einfache Dateinamen, damit niemand aus dem Ordner herauskommt. */
function ticketname($n): string {
    if (!is_string($n) || !preg_match('/^[A-Za-z0-9][A-Za-z0-9 ._-]{0,120}\.(pdf|png|jpg)$/D', $n)) fail(400, 'Ungueltiger Name');
    return $n;
}

/** Eigene Buchungsnummer der Bahn aus DIR/bahn_nummer.txt (z. B. Statusservice); leer = die App nimmt die allgemeine. */
function bahnnummer(): string {
    $n = trim((string)@file_get_contents(DIR . '/bahn_nummer.txt'));
    return preg_match('/^\+?[0-9][0-9 ]{2,24}$/D', $n) ? $n : '';
}

/** Alle Tickets; die Kopie einer Fahrkarte (Reisetag im Namen) verschwindet 30 Tage nach der Fahrt vom Server. */
function tickets(): array {
    $out = [];
    foreach (glob(DIR . '/tickets/*.{pdf,png,jpg}', GLOB_BRACE) ?: [] as $f) {
        if (preg_match('/_(\d\d)\.(\d\d)\.(\d{4})/', basename($f), $m) && mktime(0, 0, 0, (int)$m[2], (int)$m[1], (int)$m[3]) < time() - 30 * 86400) { unlink($f); continue; }
        $out[] = $f;
    }
    return $out;
}

/**
 * Neue Tickets aus dem Postfach nach DIR/tickets legen. Nur lesend: das Postfach wird schreibgeschuetzt geoeffnet, Mails bleiben ungelesen.
 * Zugang in DIR/postfach.json {"server","user","pass"}. Uebernommen werden nur Anhaenge:
 *  - Mails der Bahn: „Ticket_<Auftrag>_<Reisetag>…pdf“ ab heute (keine Rechnungen)
 *  - Mails von einem selbst mit dem Betreff „MP02“: jedes PDF, PNG oder JPG, z. B. BahnCard oder Deutschlandticket
 * Ergebnis: ok, kein Zugang, abgelehnt, nicht erreichbar oder laeuft schon.
 */
function postfach(): string {
    $datei = DIR . '/postfach.json';
    $z = json_decode((string)@file_get_contents($datei), true);
    if (!is_array($z) || empty($z['user']) || empty($z['pass'])) return 'kein Zugang';
    if (!function_exists('imap_open')) return 'nicht erreichbar';
    $sperre = fopen(DIR . '/postfach.sperre', 'c');
    if (!$sperre || !flock($sperre, LOCK_EX | LOCK_NB)) return 'laeuft schon';
    ignore_user_abort(true);
    $standDatei = DIR . '/postfach_stand.json';
    $stand = json_decode((string)@file_get_contents($standDatei), true);
    $zugang = sha1_file($datei);
    if (!is_array($stand) || ($stand['zugang'] ?? '') !== $zugang) $stand = ['zugang' => $zugang, 'uidv' => 0, 'gesehen' => []];
    $merken = function () use (&$stand, $standDatei) {
        file_put_contents($standDatei . '.tmp', json_encode($stand));
        rename($standDatei . '.tmp', $standDatei);
    };
    if (!empty($stand['abgelehnt'])) return 'abgelehnt'; // nicht immer wieder mit falschem Passwort anmelden; neuer Zugang setzt das zurueck
    foreach ([IMAP_OPENTIMEOUT, IMAP_READTIMEOUT, IMAP_WRITETIMEOUT] as $t) imap_timeout($t, 8);
    $box = '{' . ($z['server'] ?? 'mxf959.netcup.net') . ':993/imap/ssl/readonly}INBOX';
    $m = @imap_open($box, $z['user'], $z['pass'], OP_READONLY, 1);
    if (!$m) {
        $f = implode(' ', imap_errors() ?: []);
        if (preg_match('/AUTHENTICATIONFAILED|authentication fail|login fail|invalid cred/i', $f)) { $stand['abgelehnt'] = true; $merken(); return 'abgelehnt'; }
        return 'nicht erreichbar';
    }
    $st = imap_status($m, $box, SA_UIDVALIDITY);
    $uidv = $st ? $st->uidvalidity : 0;
    if ($stand['uidv'] !== $uidv) { $stand['uidv'] = $uidv; $stand['gesehen'] = []; }
    $seit = date('j-M-Y', time() - 370 * 86400); // so weit zurueck kann eine Buchung liegen
    $treffer = [];
    foreach (['bahn' => 'FROM "bahn"', 'selbst' => 'SUBJECT "MP02"'] as $art => $suche)
        foreach (imap_search($m, $suche . ' SINCE "' . $seit . '"', SE_UID) ?: [] as $uid) $treffer[$uid] = $treffer[$uid] ?? $art;
    if (!is_dir(DIR . '/tickets')) mkdir(DIR . '/tickets', 0700, true);
    ksort($treffer); // aeltere zuerst: bei gleichem Namen gilt die neueste Mail
    foreach ($treffer as $uid => $art) {
        if (in_array($uid, $stand['gesehen'], true)) continue;
        $kopf = @imap_rfc822_parse_headers((string)imap_fetchheader($m, $uid, FT_UID));
        $von = isset($kopf->from[0]) ? strtolower(($kopf->from[0]->mailbox ?? '') . '@' . ($kopf->from[0]->host ?? '')) : '';
        $recht = $art === 'bahn' ? preg_match('/@([\w-]+\.)*(bahn\.de|deutschebahn\.com)$/D', $von) : $von === strtolower($z['user']) && strcasecmp(trim($kopf->subject ?? ''), 'MP02') === 0;
        if ($recht && ($bau = imap_fetchstructure($m, $uid, FT_UID))) foreach (anhaenge($bau) as [$teil, $name, $kod]) {
            if ($art === 'bahn' && (!preg_match('/^Ticket_\d+_(\d\d)\.(\d\d)\.(\d{4})\w*\.pdf$/Di', $name, $d) || "$d[3]$d[2]$d[1]" < date('Ymd'))) continue;
            $pdf = (string)imap_fetchbody($m, $uid, $teil, FT_UID | FT_PEEK);
            $pdf = $kod === ENCBASE64 ? (string)base64_decode($pdf) : ($kod === ENCQUOTEDPRINTABLE ? quoted_printable_decode($pdf) : $pdf);
            $endung = strncmp($pdf, '%PDF', 4) === 0 ? '.pdf' : (strncmp($pdf, "\x89PNG", 4) === 0 ? '.png' : (strncmp($pdf, "\xFF\xD8\xFF", 3) === 0 ? '.jpg' : ''));
            if ($endung === '' || strlen($pdf) > 5000000) continue;
            $name = strtr($name, ['ä' => 'ae', 'ö' => 'oe', 'ü' => 'ue', 'Ä' => 'Ae', 'Ö' => 'Oe', 'Ü' => 'Ue', 'ß' => 'ss']);
            $name = substr(trim(preg_replace('/[^A-Za-z0-9 ._-]/', '', preg_replace('/\.\w+$/', '', $name)), ' ._-'), 0, 100) ?: 'Ticket';
            $tmp = DIR . '/tickets/' . $uid . '.tmp';
            if (file_put_contents($tmp, $pdf) !== strlen($pdf)) { @unlink($tmp); imap_close($m); return 'nicht erreichbar'; }
            rename($tmp, DIR . '/tickets/' . $name . $endung);
        }
        if (imap_errors()) { imap_close($m); return 'nicht erreichbar'; } // Verbindung weg: diese Mail beim naechsten Mal noch einmal
        $stand['gesehen'][] = $uid;
        $merken();
    }
    imap_close($m);
    imap_errors();
    return 'ok';
}

/** PDF- und Bildanhaenge einer Mail: [[Teilnummer, Dateiname, Kodierung], …], auch in weitergeleiteten Mails. */
function anhaenge(object $b, string $nr = ''): array {
    if (!empty($b->parts)) {
        $out = [];
        foreach ($b->parts as $i => $p) {
            // eine eingebettete Mail (message/rfc822) mit mehreren Teilen zaehlt ihre Teile direkt unter der eigenen Nummer
            $huelle = $p->type === TYPEMESSAGE && !empty($p->parts[0]->parts) ? $p->parts[0] : $p;
            $out = array_merge($out, anhaenge($huelle, ($nr === '' ? '' : $nr . '.') . ($i + 1)));
        }
        return $out;
    }
    foreach (array_merge($b->ifdparameters ? $b->dparameters : [], $b->ifparameters ? $b->parameters : []) as $p) {
        $name = $p->value;
        if (preg_match('/^(file)?name\*$/i', $p->attribute)) $name = rawurldecode(preg_replace("/^[^']*'[^']*'/", '', $name));
        elseif (!preg_match('/^(file)?name$/i', $p->attribute)) continue;
        if (strpos($name, '=?') !== false) $name = (string)@iconv_mime_decode($name, 2, 'UTF-8');
        $name = preg_replace('#^.*[/\\\\]#s', '', $name);
        if (preg_match('/\.(pdf|png|jpe?g)$/Di', $name)) return [[$nr === '' ? '1' : $nr, $name, $b->encoding]];
    }
    return [];
}

function frage(string $q, array &$d): string {
    $q = trim($q);
    if ($q === '') return 'Bitte eine Frage eingeben.';
    $key = trim((string)@file_get_contents(DIR . '/anthropic_key'));
    if ($key === '') return "Platzhalter (noch kein API-Schlüssel hinterlegt). Deine Frage kam an: „{$q}“";
    $system = 'Du hilfst Moritz auf seinem Tastentelefon Punkt MP02 (2-Zoll-Bildschirm, keine Apps, kein Browser). '
        . 'Antworte auf Deutsch, knapp und konkret: höchstens 5 kurze Sätze, kein Markdown, keine Listen mit Sternchen. '
        . 'Wenn er etwas auf eine Liste setzen will, nutze das Werkzeug auf_liste. Vorhandene Listen: ' . implode(', ', array_keys($d)) . '.';
    $tools = [[
        'name' => 'auf_liste',
        'description' => 'Setzt einen Eintrag auf eine Liste (z. B. Einkauf, Erledigen).',
        'input_schema' => ['type' => 'object', 'properties' => [
            'liste' => ['type' => 'string'], 'eintrag' => ['type' => 'string']], 'required' => ['liste', 'eintrag']],
    ]];
    $messages = [['role' => 'user', 'content' => $q]];
    for ($runde = 0; $runde < 3; $runde++) {
        $r = claude($key, $system, $messages, $tools);
        if (!is_array($r) || !isset($r['content'])) return 'Claude ist gerade nicht erreichbar.';
        $text = ''; $calls = [];
        foreach ($r['content'] as $c) {
            if ($c['type'] === 'text') $text .= $c['text'];
            if ($c['type'] === 'tool_use') $calls[] = $c;
        }
        if (($r['stop_reason'] ?? '') !== 'tool_use' || !$calls) return trim($text);
        $messages[] = ['role' => 'assistant', 'content' => $r['content']];
        $results = [];
        $d = load();   // der Aufruf oben dauert Sekunden: Eintraege, die inzwischen vom Telefon kamen, nicht ueberschreiben
        foreach ($calls as $c) {
            add($d, (string)($c['input']['liste'] ?? 'Einkauf'), (string)($c['input']['eintrag'] ?? ''));
            $results[] = ['type' => 'tool_result', 'tool_use_id' => $c['id'], 'content' => 'eingetragen'];
        }
        save($d);
        $messages[] = ['role' => 'user', 'content' => $results];
    }
    return 'Erledigt.';
}

function claude(string $key, string $system, array $messages, array $tools): ?array {
    $ch = curl_init('https://api.anthropic.com/v1/messages');
    curl_setopt_array($ch, [
        CURLOPT_POST => true, CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 45,
        CURLOPT_HTTPHEADER => ['content-type: application/json', 'x-api-key: ' . $key, 'anthropic-version: 2023-06-01'],
        CURLOPT_POSTFIELDS => json_encode(['model' => 'claude-haiku-5-5', 'max_tokens' => 400, 'system' => $system,
            'messages' => $messages, 'tools' => $tools], JSON_UNESCAPED_UNICODE),
    ]);
    $out = curl_exec($ch);
    curl_close($ch);
    return $out ? json_decode((string)$out, true) : null;
}

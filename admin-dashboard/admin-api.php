<?php
/**
 * API d'administration des licences SmartStore (v9.6.0).
 * Protégée par SMARTSTORE_ADMIN_TOKEN (en-tête X-Admin-Token). HTTPS obligatoire.
 * Actions (JSON POST) : {"action":"list"} | {"action":"create","note":"..."} | {"action":"revoke","key":"XXXX-XXXX-XXXX"}
 * Variables d'environnement :
 *   - SMARTSTORE_ADMIN_TOKEN (min 32 caractères)
 *   - SMARTSTORE_LICENSE_DB (fichier JSON hors dossier public)
 *   - SMARTSTORE_RATE_LIMIT_DIR (optionnel, répertoire privé hors dossier public)
 *   - SMARTSTORE_ALLOWED_ORIGIN (optionnel, origine exacte autorisée pour CORS)
 *   - SMARTSTORE_TRUST_PROXY (optionnel, "1" uniquement derrière un reverse proxy HTTPS de confiance)
 *   - SMARTSTORE_ADMIN_AUDIT_LOG (optionnel, fichier JSONL d'audit des actions)
 */
header('Content-Type: application/json; charset=utf-8');
header('X-Content-Type-Options: nosniff');
header('Strict-Transport-Security: max-age=31536000; includeSubDomains');
header('Cache-Control: no-store');

function out(array $a, int $code = 200): void {
    http_response_code($code);
    echo json_encode($a, JSON_UNESCAPED_UNICODE);
    exit;
}

function apply_cors(): void {
    $allowed = trim((string)(getenv('SMARTSTORE_ALLOWED_ORIGIN') ?: ''));
    $origin  = trim((string)($_SERVER['HTTP_ORIGIN'] ?? ''));
    if ($allowed !== '' && $origin !== '' && hash_equals($allowed, $origin)) {
        header('Access-Control-Allow-Origin: ' . $allowed);
        header('Vary: Origin');
        header('Access-Control-Allow-Headers: Content-Type, X-Admin-Token');
        header('Access-Control-Allow-Methods: POST, OPTIONS');
    }
    if (($_SERVER['REQUEST_METHOD'] ?? '') === 'OPTIONS') {
        http_response_code(204);
        exit;
    }
}

function is_https(): bool {
    if (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off') return true;
    if (getenv('SMARTSTORE_TRUST_PROXY') === '1') {
        return strtolower((string)($_SERVER['HTTP_X_FORWARDED_PROTO'] ?? '')) === 'https';
    }
    return false;
}

function client_ip(): string {
    if (getenv('SMARTSTORE_TRUST_PROXY') === '1' && !empty($_SERVER['HTTP_X_FORWARDED_FOR'])) {
        $parts = explode(',', (string)$_SERVER['HTTP_X_FORWARDED_FOR']);
        $first = trim($parts[0]);
        if (filter_var($first, FILTER_VALIDATE_IP)) return $first;
    }
    return (string)($_SERVER['REMOTE_ADDR'] ?? 'unknown');
}

function enforce_rate_limit(string $bucket, int $maxPerMinute = 30): void {
    $ip = client_ip();
    $baseDir = trim((string)(getenv('SMARTSTORE_RATE_LIMIT_DIR') ?: ''));
    if ($baseDir === '') {
        $baseDir = rtrim(sys_get_temp_dir(), '/') . '/smartstore_rl_private';
    }
    if (!is_dir($baseDir) && !@mkdir($baseDir, 0700, true) && !is_dir($baseDir)) {
        out(['ok' => false, 'error' => 'rate limit storage unavailable'], 503);
    }
    $file = rtrim($baseDir, '/') . '/rl_' . $bucket . '_' . hash('sha256', $ip) . '.json';
    $now = time();
    $fp = @fopen($file, 'c+');
    if (!$fp) {
        out(['ok' => false, 'error' => 'rate limit storage unavailable'], 503);
    }
    flock($fp, LOCK_EX);
    $raw = stream_get_contents($fp);
    $hits = $raw ? (json_decode($raw, true) ?: []) : [];
    $hits = array_values(array_filter($hits, fn($t) => is_int($t) && ($now - $t) < 60));
    if (count($hits) >= $maxPerMinute) {
        flock($fp, LOCK_UN);
        fclose($fp);
        out(['ok' => false, 'error' => 'too many requests'], 429);
    }
    $hits[] = $now;
    ftruncate($fp, 0);
    rewind($fp);
    fwrite($fp, json_encode($hits));
    fflush($fp);
    flock($fp, LOCK_UN);
    fclose($fp);
}

function save_db_atomic(string $dbPath, array $db): bool {
    $dir = dirname($dbPath);
    $tmp = @tempnam($dir, '.smartstore_db_');
    if ($tmp === false) return false;
    $json = json_encode($db, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT);
    if ($json === false) { @unlink($tmp); return false; }
    if (@file_put_contents($tmp, $json, LOCK_EX) === false) { @unlink($tmp); return false; }
    @chmod($tmp, 0600);
    if (!@rename($tmp, $dbPath)) { @unlink($tmp); return false; }
    return true;
}

function audit_admin(string $action, string $detail = ''): void {
    $logFile = trim((string)(getenv('SMARTSTORE_ADMIN_AUDIT_LOG') ?: ''));
    if ($logFile === '') return;
    $entry = json_encode([
        'ts' => date('c'),
        'ip' => client_ip(),
        'action' => $action,
        'detail' => substr($detail, 0, 120),
    ], JSON_UNESCAPED_UNICODE);
    if ($entry !== false) {
        @file_put_contents($logFile, $entry . "\n", FILE_APPEND | LOCK_EX);
    }
}

apply_cors();
enforce_rate_limit('admin', 30);

if (!is_https()) out(['ok' => false, 'error' => 'https required'], 400);
if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') out(['ok' => false, 'error' => 'method'], 405);

$adminToken = getenv('SMARTSTORE_ADMIN_TOKEN') ?: '';
$dbPath     = getenv('SMARTSTORE_LICENSE_DB') ?: '';
if (strlen($adminToken) < 32 || $dbPath === '') out(['ok' => false, 'error' => 'server not configured'], 500);

$given = $_SERVER['HTTP_X_ADMIN_TOKEN'] ?? '';
if (!hash_equals($adminToken, $given)) {
    usleep(500000);
    audit_admin('auth_failed');
    out(['ok' => false, 'error' => 'unauthorized'], 401);
}

$data = json_decode(file_get_contents('php://input', false, null, 0, 4096), true);
if (!is_array($data)) out(['ok' => false, 'error' => 'JSON invalide'], 400);
$action = (string)($data['action'] ?? '');

$lockPath = $dbPath . '.lock';
$lockFp = @fopen($lockPath, 'c');
if (!$lockFp || !flock($lockFp, LOCK_EX)) {
    out(['ok' => false, 'error' => 'storage'], 500);
}

$raw = is_file($dbPath) ? (string)@file_get_contents($dbPath) : '';
$db = $raw !== '' ? (json_decode($raw, true) ?: []) : [];

if ($action === 'list') {
    flock($lockFp, LOCK_UN); fclose($lockFp);
    out(['ok' => true, 'licenses' => $db]);
}

if ($action === 'create') {
    $key = '';
    do {
        $hex = strtoupper(bin2hex(random_bytes(8)));
        $key = substr($hex, 0, 4) . '-' . substr($hex, 4, 4) . '-' . substr($hex, 8, 4) . '-' . substr($hex, 12, 4);
    } while (isset($db[$key]));
    $note = substr((string)($data['note'] ?? ''), 0, 200);
    $db[$key] = [
        'deviceId' => null,
        'revoked' => false,
        'createdAt' => date('c'),
        'note' => $note,
    ];
    $saved = save_db_atomic($dbPath, $db);
    flock($lockFp, LOCK_UN); fclose($lockFp);
    if (!$saved) out(['ok' => false, 'error' => 'storage write failed'], 500);
    audit_admin('create', substr(hash('sha256', $key), 0, 16) . ' ' . $note);
    out(['ok' => true, 'key' => $key]);
}

if ($action === 'revoke') {
    $key = strtoupper(trim((string)($data['key'] ?? '')));
    if (!isset($db[$key])) {
        flock($lockFp, LOCK_UN); fclose($lockFp);
        out(['ok' => false, 'error' => 'clé introuvable'], 404);
    }
    $db[$key]['revoked'] = true;
    $db[$key]['revokedAt'] = date('c');
    $saved = save_db_atomic($dbPath, $db);
    flock($lockFp, LOCK_UN); fclose($lockFp);
    if (!$saved) out(['ok' => false, 'error' => 'storage write failed'], 500);
    audit_admin('revoke', substr(hash('sha256', $key), 0, 16));
    out(['ok' => true]);
}

flock($lockFp, LOCK_UN); fclose($lockFp);
out(['ok' => false, 'error' => 'action inconnue'], 400);

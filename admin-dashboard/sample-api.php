<?php
/**
 * Serveur d'activation SmartStore (v9.6.0).
 * - Les clés sont dans LICENSE_DB (JSON, hors dossier public).
 * - Chaque clé est liée au premier appareil qui l'utilise.
 * - Le jeton renvoyé est signé en RSA-SHA256 avec SMARTSTORE_PRIVATE_KEY (hors dossier public)
 *   et inclut désormais `ver`, `iat`, `exp`, et `keyHash`.
 * Variables d'environnement :
 *   - SMARTSTORE_PRIVATE_KEY, SMARTSTORE_LICENSE_DB
 *   - SMARTSTORE_ALLOWED_ORIGIN (optionnel, origine exacte autorisée pour CORS)
 *   - SMARTSTORE_RATE_LIMIT_DIR (optionnel, répertoire privé hors dossier public)
 *   - SMARTSTORE_TRUST_PROXY (optionnel, "1" uniquement derrière un reverse proxy HTTPS de confiance)
 *   - SMARTSTORE_TOKEN_TTL_DAYS (optionnel, défaut 365)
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
        header('Access-Control-Allow-Headers: Content-Type');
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

function enforce_rate_limit(string $bucket, int $maxPerMinute = 15): void {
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

apply_cors();
enforce_rate_limit('activate', 15);

if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') out(['ok' => false, 'error' => 'method'], 405);
if (!is_https()) out(['ok' => false, 'error' => 'https required'], 400);

$privPath = getenv('SMARTSTORE_PRIVATE_KEY') ?: '';
$dbPath   = getenv('SMARTSTORE_LICENSE_DB') ?: '';
if ($privPath === '' || $dbPath === '' || !is_readable($privPath)) out(['ok' => false, 'error' => 'server not configured'], 500);

$data = json_decode(file_get_contents('php://input', false, null, 0, 4096), true);
if (!is_array($data)) out(['ok' => false, 'error' => 'JSON invalide'], 400);
$deviceId = strtoupper(trim((string)($data['deviceId'] ?? '')));
$key      = strtoupper(trim((string)($data['key'] ?? '')));
$emailRaw = substr(trim((string)($data['email'] ?? '')), 0, 200);
$email    = ($emailRaw === '' || filter_var($emailRaw, FILTER_VALIDATE_EMAIL)) ? $emailRaw : '';

if ($deviceId === '' || $key === '' || strlen($deviceId) > 64 || strlen($key) > 64) {
    out(['ok' => false, 'error' => 'بيانات ناقصة'], 400);
}

$lockPath = $dbPath . '.lock';
$lockFp = @fopen($lockPath, 'c');
if (!$lockFp || !flock($lockFp, LOCK_EX)) {
    out(['ok' => false, 'error' => 'storage'], 500);
}

$raw = is_file($dbPath) ? (string)@file_get_contents($dbPath) : '';
$db = $raw !== '' ? (json_decode($raw, true) ?: []) : [];

$match = null;
foreach ($db as $storedKey => $entry) {
    if (hash_equals((string)$storedKey, $key)) { $match = $storedKey; break; }
}
if ($match === null || !empty($db[$match]['revoked'])) {
    flock($lockFp, LOCK_UN); fclose($lockFp);
    out(['ok' => false, 'error' => 'مفتاح غير صالح'], 403);
}
if (empty($db[$match]['deviceId'])) {
    $db[$match]['deviceId'] = $deviceId;
    $db[$match]['activatedAt'] = date('c');
    $db[$match]['email'] = $email;
} elseif (!hash_equals((string)$db[$match]['deviceId'], $deviceId)) {
    flock($lockFp, LOCK_UN); fclose($lockFp);
    out(['ok' => false, 'error' => 'المفتاح مستعمل على جهاز آخر'], 403);
}

$saved = save_db_atomic($dbPath, $db);
flock($lockFp, LOCK_UN); fclose($lockFp);
if (!$saved) out(['ok' => false, 'error' => 'storage write failed'], 500);

$ttlDays = (int)(getenv('SMARTSTORE_TOKEN_TTL_DAYS') ?: 365);
if ($ttlDays < 1 || $ttlDays > 3650) $ttlDays = 365;
$now = time();
$payload = json_encode([
    'ver' => 2,
    'deviceId' => $deviceId,
    'keyHash' => hash('sha256', $match),
    'iat' => $now,
    'exp' => $now + ($ttlDays * 86400),
], JSON_UNESCAPED_UNICODE);

$priv = openssl_pkey_get_private('file://' . $privPath);
if (!$priv || !openssl_sign($payload, $sig, $priv, OPENSSL_ALGO_SHA256)) {
    out(['ok' => false, 'error' => 'signing'], 500);
}
out(['ok' => true, 'token' => base64_encode($payload) . '.' . base64_encode($sig)]);

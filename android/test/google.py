"""Does Google accept the Firebase file (secret MIVO_GOOGLE_SERVICES)? Asks for an installation the way the app does, and says only yes, or
Google's reason; never the key or the numbers. A file Google refuses builds an app whose alerts never arrive, with nothing said anywhere."""
import base64, json, os, re, urllib.error, urllib.request
t = os.environ.get('MIVO_GOOGLE_SERVICES', '').strip()
if not t:
    print('Google: no file'); raise SystemExit
try:
    j = json.loads(t)
    c = next(c for c in j['client'] if c['client_info']['android_client_info']['package_name'] == 'com.mivoo.app')
    app, sender, project = c['client_info']['mobilesdk_app_id'], j['project_info']['project_number'], j['project_info']['project_id']
    keys = [k['current_key'] for k in c['api_key']]
except Exception as x:
    print('Google: the file is not whole,', type(x).__name__); raise SystemExit
print('File: %d app(s), %d key(s), key looks right: %s, project number and app belong together: %s, key has spaces: %s' % (
    len(j['client']), len(keys), bool(re.fullmatch(r'AIza[0-9A-Za-z_-]{35}', keys[0] if keys else '')), app.split(':')[1:2] == [sender], any(re.search(r'\s', k) for k in keys)))
hide = lambda s: re.sub(r'\d{6,}', '(number)', re.sub(r'AIza[0-9A-Za-z_-]+', '(key)', s))
b = bytearray(os.urandom(17)); b[0] = 0x70 | b[0] & 15
fid = base64.urlsafe_b64encode(bytes(b)).decode()[:22]
for n, k in enumerate(keys):
    r = urllib.request.Request('https://firebaseinstallations.googleapis.com/v1/projects/%s/installations' % project, method='POST',
        data=json.dumps({'fid': fid, 'appId': app, 'authVersion': 'FIS_v2', 'sdkVersion': 'a:18.0.0'}).encode(),
        headers={'Content-Type': 'application/json', 'x-goog-api-key': k, 'X-Android-Package': 'com.mivoo.app'})
    try:
        print('Google, key %d: accepted, %d' % (n + 1, urllib.request.urlopen(r, timeout=20).status))
    except urllib.error.HTTPError as x:
        try:
            e = json.loads(x.read())['error']
            why = [d.get('reason') or '' for d in e.get('details', [])]
            print('Google, key %d: refused, %d %s %s: %s' % (n + 1, x.code, e.get('status'), [w for w in why if w], hide(e.get('message', ''))[:300]))
        except Exception:
            print('Google, key %d: refused, %d' % (n + 1, x.code))
    except Exception as x:
        print('Google, key %d: no answer, %s' % (n + 1, type(x).__name__))

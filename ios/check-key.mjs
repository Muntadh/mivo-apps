// Says whether App Store Connect accepts the upload key, before anything is built. Prints no part of the key.
import { createPrivateKey, sign } from 'node:crypto';
const { KID = '', ISS = '', P8 = '' } = process.env, fail = m => { console.log('::error::' + m); process.exit(1); };
if (!KID || !ISS || !P8) fail('Add ASC_KEY_ID, ASC_ISSUER_ID and ASC_KEY_P8 in the repository secrets');
console.log('key ID:', KID.length, 'characters; issuer:', ISS.length, 'characters; file:', P8.trim().split('\n').length, 'lines, header', /^-----BEGIN PRIVATE KEY-----/.test(P8.trim()), 'footer', /-----END PRIVATE KEY-----$/.test(P8.trim()));
let key;
try { key = createPrivateKey(P8.trim() + '\n'); } catch { fail('ASC_KEY_P8 is not a whole .p8 file: paste everything in it, the BEGIN and END lines too'); }
const b = o => Buffer.from(JSON.stringify(o)).toString('base64url'), now = Math.floor(Date.now() / 1000);
const head = b({ alg: 'ES256', kid: KID.trim(), typ: 'JWT' }) + '.' + b({ iss: ISS.trim(), iat: now - 20, exp: now + 600, aud: 'appstoreconnect-v1' });
const r = await fetch('https://api.appstoreconnect.apple.com/v1/apps?fields[apps]=bundleId&limit=5', { headers: { authorization: 'Bearer ' + head + '.' + sign('sha256', Buffer.from(head), { key, dsaEncoding: 'ieee-p1363' }).toString('base64url') } });
const j = await r.json().catch(() => ({}));
console.log('App Store Connect says', r.status, (j.errors || []).map(e => e.code).join(', '), (j.data || []).map(a => a.attributes.bundleId).join(', '));
if (r.status !== 200) fail('App Store Connect refuses the key (' + r.status + ')');

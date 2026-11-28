// US-22 con el SDK CLIENTE: fichas de jugador separadas en playerProfiles/{id} (deportivo) y
// playerPrivate/{id} (físicos, contacto y emergencia), acceso de la entrenadora por
// playerCoachLinks/{playerId}_{coachId} y, si el emulador de Storage está arrancado, storage.rules.
// Replica PlayerProfileRepository (saveProfile, ensureCoachLink, uploadPhoto) y el borrado de la foto
// antigua del equipo de TeamsViewModel.
//
// - Solo emulador: auth 127.0.0.1:9099, firestore 127.0.0.1:8080 y (opcional) storage 127.0.0.1:9199,
//   proyecto demo-sportpro. Sin el emulador de Storage, esos casos se saltan y se avisa.
// - Usa el SDK web `firebase` instalado en tests/rules/node_modules (se carga con createRequire).
// - Sale con código 1 si algo falla.
import { createRequire } from 'node:module';
const require = createRequire(new URL('../rules/package.json', import.meta.url));
const { initializeApp } = require('firebase/app');
const { getAuth, connectAuthEmulator, signInWithEmailAndPassword } = require('firebase/auth');
const { getFirestore, connectFirestoreEmulator, doc, setDoc, getDoc, updateDoc, deleteDoc, writeBatch,
  serverTimestamp, deleteField } = require('firebase/firestore');
const { getStorage, connectStorageEmulator, ref, uploadBytes, getBytes, deleteObject } = require('firebase/storage');

const project = 'demo-sportpro';
const bucket = `${project}.appspot.com`;
const root = `http://127.0.0.1:8080/v1/projects/${project}/databases/(default)/documents`;
const authUrl = 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1';
const storageUrl = 'http://127.0.0.1:9199';
const password = 'SportProLocal2026!';
const run = Date.now().toString(36);
const J = { 'Content-Type': 'application/json' };
// "Bearer owner" se salta las reglas: solo para preparar datos.
const raw = async (url, method = 'GET', body) => (await fetch(url, { method, headers: { ...J, Authorization: 'Bearer owner' }, ...(body ? { body: JSON.stringify(body) } : {}) })).json();
const val = (v) => v instanceof Date ? { timestampValue: v.toISOString() } : Array.isArray(v) ? { arrayValue: { values: v.map(val) } }
  : typeof v === 'boolean' ? { booleanValue: v } : typeof v === 'number' ? { integerValue: String(v) }
  : typeof v === 'object' && v !== null ? { mapValue: { fields: Object.fromEntries(Object.entries(v).map(([k, x]) => [k, val(x)])) } } : { stringValue: v };
const seed = (path, data) => raw(`${root}/${path}`, 'PATCH', { fields: Object.fromEntries(Object.entries(data).filter(([, v]) => v !== undefined).map(([k, v]) => [k, val(v)])) });
const unseed = (path) => fetch(`${root}/${path}`, { method: 'DELETE', headers: { Authorization: 'Bearer owner' } });

const hasStorage = await fetch(`${storageUrl}/v0/b/${bucket}/o`).then(() => true, () => false);

async function user(name, roles, verified = true) {
  const email = `${name}-${run}@sportpro.test`;
  const r = await fetch(`${authUrl}/accounts:signUp?key=local`, { method: 'POST', headers: J, body: JSON.stringify({ email, password, returnSecureToken: true }) }).then((x) => x.json());
  if (verified) await fetch(`${authUrl}/accounts:update`, { method: 'POST', headers: { ...J, Authorization: 'Bearer owner' }, body: JSON.stringify({ localId: r.localId, emailVerified: true }) });
  await seed(`users/${r.localId}`, { roles });
  const app = initializeApp({ projectId: project, apiKey: 'local', storageBucket: bucket }, `${name}-${run}`);
  const auth = getAuth(app); connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });
  const db = getFirestore(app); connectFirestoreEmulator(db, '127.0.0.1', 8080);
  const st = getStorage(app); connectStorageEmulator(st, '127.0.0.1', 9199);
  await signInWithEmailAndPassword(auth, email, password);
  return { uid: r.localId, email, name, db, st };
}

// ---------- Datos ----------
const coach = await user('entrenadora', ['ENTRENADOR']);
const otherCoach = await user('otra-entrenadora', ['ENTRENADOR']);
const p1 = await user('paula', ['JUGADOR']);
const p2 = await user('jugadora-otro-equipo', ['JUGADOR']);
const legacy = await user('jugadora-antigua', ['JUGADOR']);
const guardian = await user('tutora', ['PADRE / TUTOR']);
const pendingGuardian = await user('tutora-pendiente', ['PADRE / TUTOR']);
const admin = await user('admin', []);
for (const c of [coach, otherCoach]) await seed(`coachApprovals/${c.uid}`, { approved: true });
await seed(`admins/${admin.uid}`, { since: new Date() });
const team = `eq-${run}`, team3 = `eq3-${run}`;
await seed(`teams/${team}`, { createdBy: coach.uid, name: 'Halcones', type: 'EQUIPO', categories: ['SUB-12'] });
await seed(`teams/${team3}`, { createdBy: otherCoach.uid, name: 'Águilas', type: 'EQUIPO', categories: ['SUB-12'] });
for (const p of [p1, legacy]) await seed(`teamMemberships/${team}_${p.uid}`, { teamId: team, userId: p.uid, playerName: p.name, category: 'SUB-12' });
await seed(`teamMemberships/${team3}_${p2.uid}`, { teamId: team3, userId: p2.uid, playerName: 'Otra', category: 'SUB-12' });
await seed(`guardianLinks/${p1.uid}_${guardian.uid}`, { playerId: p1.uid, guardianId: guardian.uid, inviteId: 'x', status: 'ACTIVE' });
await seed(`guardianLinks/${p1.uid}_${pendingGuardian.uid}`, { playerId: p1.uid, guardianId: pendingGuardian.uid, inviteId: 'y', status: 'PENDING' });
await seed(`playerProfiles/${p1.uid}`, { fullName: 'Paula', position: 'Defensa central', dominantFoot: 'Derecho', updatedBy: p1.uid });
await seed(`playerPrivate/${p1.uid}`, { heightCm: 150, weightKg: 40, phone: '999111222', contactEmail: 'paula@x.test',
  emergencyName: 'Ana', emergencyRelation: 'Madre', emergencyPhone: '999333444', updatedAt: new Date() });
// Perfil anterior a la separación: los campos sensibles siguen en playerProfiles.
await seed(`playerProfiles/${legacy.uid}`, { fullName: 'Antigua', position: 'Lateral', dominantFoot: 'Izquierdo', updatedBy: legacy.uid,
  phone: '988777666', emergencyPhone: '977666555', heightCm: 140 });

let count = 0, failures = 0;
const out = (label, ok, detail = '') => { count++; if (!ok) failures++; console.log(`${ok ? 'PASS' : 'FAIL'} ${count}. ${label}${detail ? ': ' + detail : ''}`); };
const code = (p) => p.then(() => 'OK', (e) => e.code ?? e.message ?? String(e));
const expectOk = async (label, p) => { const c = await code(p); out(label, c === 'OK', c); };
const expectDenied = async (label, p) => { const c = await code(p); out(label, c === 'permission-denied' || c === 'storage/unauthorized', c); };

// ---------- Réplica de PlayerProfileRepository ----------
const SENSITIVE = ['heightCm', 'weightKg', 'phone', 'contactEmail', 'emergencyName', 'emergencyRelation', 'emergencyPhone'];
const readSport = (u, pid) => getDoc(doc(u.db, 'playerProfiles', pid));
const readPrivate = (u, pid) => getDoc(doc(u.db, 'playerPrivate', pid));
const ensureCoachLink = (u, pid, teamId) => setDoc(doc(u.db, 'playerCoachLinks', `${pid}_${u.uid}`), { playerId: pid, coachId: u.uid, teamId });
const saveProfile = (u, pid, includePrivate, extra = {}) => {
  const sport = { fullName: 'Paula R.', position: 'Lateral', dominantFoot: 'Ambos', updatedAt: serverTimestamp(), updatedBy: u.uid, ...extra };
  const batch = writeBatch(u.db);
  if (includePrivate) {
    for (const f of SENSITIVE) sport[f] = deleteField();
    batch.set(doc(u.db, 'playerPrivate', pid), { heightCm: 151, weightKg: 41, phone: '999000111', contactEmail: 'p@x.test',
      emergencyName: 'Ana', emergencyRelation: 'Madre', emergencyPhone: '999333444', updatedAt: serverTimestamp() });
  }
  batch.set(doc(u.db, 'playerProfiles', pid), sport, { merge: true });
  return batch.commit();
};
const writePrivate = (u, pid) => setDoc(doc(u.db, 'playerPrivate', pid), { phone: '000', updatedAt: serverTimestamp() }, { merge: true });

// ---------- Lectura (criterios 1, 2 y 3) ----------
console.log('— Lectura de fichas');
for (const [label, read] of [['deportivo', readSport], ['sensible', readPrivate]]) {
  await expectOk(`jugador lee su perfil ${label}`, read(p1, p1.uid));
  await expectOk(`tutor ACTIVE lee el perfil ${label}`, read(guardian, p1.uid));
  await expectDenied(`tutor PENDING no lee el perfil ${label}`, read(pendingGuardian, p1.uid));
  await expectDenied(`entrenadora dueña SIN acceso registrado no lee el perfil ${label}`, read(coach, p1.uid));
  await expectDenied(`otro jugador no lee el perfil ${label}`, read(p2, p1.uid));
  await expectDenied(`entrenadora ajena no lee el perfil ${label}`, read(otherCoach, p1.uid));
  await expectOk(`admin lee el perfil ${label}`, read(admin, p1.uid));
}
await expectOk('entrenadora dueña registra acceso por su equipo (playerCoachLinks)', ensureCoachLink(coach, p1.uid, team));
await expectOk('entrenadora dueña lee el perfil deportivo', readSport(coach, p1.uid));
await expectOk('entrenadora dueña lee el perfil sensible', readPrivate(coach, p1.uid));
await expectDenied('entrenadora ajena no registra acceso con un equipo que no es suyo', ensureCoachLink(otherCoach, p1.uid, team));
await expectDenied('entrenadora ajena no registra acceso con su equipo si el jugador no es miembro', ensureCoachLink(otherCoach, p1.uid, team3));
await expectDenied('nadie lee playerCoachLinks (ni la propia entrenadora)', getDoc(doc(coach.db, 'playerCoachLinks', `${p1.uid}_${coach.uid}`)));
await expectOk('entrenadora dueña lee los campos sensibles antiguos de un perfil sin migrar',
  ensureCoachLink(coach, legacy.uid, team).then(() => readSport(coach, legacy.uid)));
await expectDenied('otro jugador no lee los campos sensibles antiguos de un perfil sin migrar', readSport(p2, legacy.uid));

// ---------- Escritura (criterios 4, 5 y 6) ----------
console.log('— Escritura de fichas');
await expectOk('jugador guarda todo lo suyo (deportivo + sensible, batch de saveProfile)', saveProfile(p1, p1.uid, true));
await expectOk('jugador con perfil antiguo migra: borra los sensibles de playerProfiles y crea playerPrivate', saveProfile(legacy, legacy.uid, true));
const migrated = await getDoc(doc(legacy.db, 'playerProfiles', legacy.uid));
out('tras migrar, playerProfiles ya no tiene campos sensibles', !SENSITIVE.some((f) => migrated.data()?.[f] !== undefined));
await expectDenied('jugador no añade campos sensibles a playerProfiles', updateDoc(doc(p1.db, 'playerProfiles', p1.uid), { phone: '111', updatedBy: p1.uid }));
await expectDenied('jugador no borra su perfil deportivo', deleteDoc(doc(p1.db, 'playerProfiles', p1.uid)));
await expectDenied('jugador no borra su perfil sensible', deleteDoc(doc(p1.db, 'playerPrivate', p1.uid)));
await expectOk('entrenadora dueña cambia datos deportivos', saveProfile(coach, p1.uid, false, { position: 'Delantero' }));
await expectDenied('entrenadora dueña no cambia el teléfono en playerProfiles', updateDoc(doc(coach.db, 'playerProfiles', p1.uid), { phone: '111', updatedBy: coach.uid }));
await expectDenied('entrenadora dueña no escribe playerPrivate', writePrivate(coach, p1.uid));
await expectDenied('entrenadora ajena no cambia datos deportivos', saveProfile(otherCoach, p1.uid, false));
await expectDenied('tutor ACTIVE no cambia datos deportivos', saveProfile(guardian, p1.uid, false));
await expectDenied('tutor ACTIVE no escribe playerPrivate', writePrivate(guardian, p1.uid));
await expectDenied('admin no cambia datos deportivos', saveProfile(admin, p1.uid, false));
await expectDenied('admin no escribe playerPrivate', writePrivate(admin, p1.uid));
await expectDenied('otro jugador no cambia datos deportivos', saveProfile(p2, p1.uid, false));
await expectDenied('otro jugador no escribe playerPrivate', writePrivate(p2, p1.uid));

// ---------- La entrenadora pierde el acceso al salir el jugador del equipo ----------
console.log('— Membresía eliminada');
await unseed(`teamMemberships/${team}_${p1.uid}`);
await expectDenied('sin membresía, la entrenadora ya no lee el perfil deportivo', readSport(coach, p1.uid));
await expectDenied('sin membresía, la entrenadora ya no lee el perfil sensible', readPrivate(coach, p1.uid));
await expectDenied('sin membresía, la entrenadora ya no cambia datos deportivos', saveProfile(coach, p1.uid, false));
await expectOk('sin membresía, el jugador sigue leyendo su perfil', readPrivate(p1, p1.uid));
await expectOk('sin membresía, el tutor ACTIVE sigue leyendo el perfil', readPrivate(guardian, p1.uid));
await seed(`teamMemberships/${team}_${p1.uid}`, { teamId: team, userId: p1.uid, playerName: 'Paula', category: 'SUB-12' });

// ---------- storage.rules ----------
if (!hasStorage) {
  console.log('— Storage: emulador no disponible en 127.0.0.1:9199; casos de Storage SALTADOS');
} else {
  console.log('— Storage');
  const img = new Uint8Array([0xff, 0xd8, 0xff, 0xd9]);
  const meta = { contentType: 'image/jpeg' };
  const seedObject = (name) => fetch(`${storageUrl}/v0/b/${bucket}/o?name=${encodeURIComponent(name)}`,
    { method: 'POST', headers: { Authorization: 'Bearer owner', 'Content-Type': 'image/jpeg' }, body: img });
  const teamPhoto = (u) => ref(u.st, `teams/${team}/profile`);
  const playerPhoto = (u, pid) => ref(u.st, `playerProfiles/${pid}/photo.jpg`);
  await expectOk('dueña sube la foto antigua de su equipo', uploadBytes(teamPhoto(coach), img, meta));
  await expectDenied('entrenadora ajena no sube la foto de un equipo ajeno', uploadBytes(teamPhoto(otherCoach), img, meta));
  await expectDenied('jugador miembro no sube la foto del equipo', uploadBytes(teamPhoto(p1), img, meta));
  await expectDenied('entrenadora ajena no borra la foto de un equipo ajeno', deleteObject(teamPhoto(otherCoach)));
  await expectOk('cualquier usuario autenticado sigue viendo la foto del equipo', getBytes(teamPhoto(p2)));
  await expectOk('dueña borra la foto antigua al eliminar el equipo (TeamsViewModel)', deleteObject(teamPhoto(coach)));
  await expectDenied('jugador ya no sube su foto a Storage (se guarda en base64)', uploadBytes(playerPhoto(p1, p1.uid), img, meta));
  await expectDenied('jugador no sube la foto de otro jugador', uploadBytes(playerPhoto(p2, p1.uid), img, meta));
  await seedObject(`playerProfiles/${p1.uid}/photo.jpg`);
  await expectOk('jugador sigue leyendo su foto antigua de Storage', getBytes(playerPhoto(p1, p1.uid)));
  await expectDenied('jugador no borra su foto antigua de Storage', deleteObject(playerPhoto(p1, p1.uid)));
  await expectDenied('otro jugador no lee la foto antigua', getBytes(playerPhoto(p2, p1.uid)));
  await expectOk('tutor ACTIVE lee la foto antigua', getBytes(playerPhoto(guardian, p1.uid)));
  await expectDenied('tutor PENDING no lee la foto antigua', getBytes(playerPhoto(pendingGuardian, p1.uid)));
  await expectOk('admin lee la foto antigua', getBytes(playerPhoto(admin, p1.uid)));
  await expectOk('entrenadora dueña (con acceso registrado) lee la foto antigua', getBytes(playerPhoto(coach, p1.uid)));
  await expectDenied('entrenadora ajena aprobada no lee la foto antigua', getBytes(playerPhoto(otherCoach, p1.uid)));
  await unseed(`teamMemberships/${team}_${p1.uid}`);
  await expectDenied('sin membresía, la entrenadora dueña ya no lee la foto antigua', getBytes(playerPhoto(coach, p1.uid)));
  await seed(`teamMemberships/${team}_${p1.uid}`, { teamId: team, userId: p1.uid, playerName: 'Paula', category: 'SUB-12' });
}

console.log(`\nRESULTADO: ${count - failures}/${count} OK${failures ? `, ${failures} FALLAN` : ''}${hasStorage ? '' : ' (Storage saltado)'}`);
process.exit(failures ? 1 : 0);

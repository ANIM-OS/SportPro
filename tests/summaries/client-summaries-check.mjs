// US-23/24 con el SDK CLIENTE: resumen del partido en matchSummaries/{matchId}. Replica
// MatchSummaryRepository (saveDraft, saveText, approve y deleteForMatch de la cascada de MatchCleanup).
// La IA no se llama aquí: el texto del borrador es fijo (la app la usa detrás de SummaryGenerator).
//
// - Solo emulador: auth 127.0.0.1:9099 y firestore 127.0.0.1:8080, proyecto demo-sportpro.
// - Usa el SDK web `firebase` instalado en tests/rules/node_modules (se carga con createRequire).
// - Sale con código 1 si algo falla. Un caso que superara el límite de 10 get()/exists() fallaría.
import { createRequire } from 'node:module';
const require = createRequire(new URL('../rules/package.json', import.meta.url));
const { initializeApp } = require('firebase/app');
const { getAuth, connectAuthEmulator, signInWithEmailAndPassword } = require('firebase/auth');
const { getFirestore, connectFirestoreEmulator, doc, setDoc, getDoc, updateDoc, deleteDoc, serverTimestamp, Timestamp } = require('firebase/firestore');

const project = 'demo-sportpro';
const root = `http://127.0.0.1:8080/v1/projects/${project}/databases/(default)/documents`;
const authUrl = 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1';
const password = 'SportProLocal2026!';
const run = Date.now().toString(36);
const J = { 'Content-Type': 'application/json' };
// "Bearer owner" se salta las reglas: solo para preparar datos.
const raw = async (url, method = 'GET', body) => (await fetch(url, { method, headers: { ...J, Authorization: 'Bearer owner' }, ...(body ? { body: JSON.stringify(body) } : {}) })).json();
const val = (v) => v instanceof Date ? { timestampValue: v.toISOString() } : Array.isArray(v) ? { arrayValue: { values: v.map(val) } }
  : typeof v === 'boolean' ? { booleanValue: v } : typeof v === 'number' ? { integerValue: String(v) }
  : typeof v === 'object' && v !== null ? { mapValue: { fields: Object.fromEntries(Object.entries(v).map(([k, x]) => [k, val(x)])) } } : { stringValue: v };
const seed = (path, data) => raw(`${root}/${path}`, 'PATCH', { fields: Object.fromEntries(Object.entries(data).filter(([, v]) => v !== undefined).map(([k, v]) => [k, val(v)])) });

async function user(name, roles, verified = true) {
  const email = `${name}-${run}@sportpro.test`;
  const r = await fetch(`${authUrl}/accounts:signUp?key=local`, { method: 'POST', headers: J, body: JSON.stringify({ email, password, returnSecureToken: true }) }).then((x) => x.json());
  if (verified) await fetch(`${authUrl}/accounts:update`, { method: 'POST', headers: { ...J, Authorization: 'Bearer owner' }, body: JSON.stringify({ localId: r.localId, emailVerified: true }) });
  await seed(`users/${r.localId}`, { roles });
  const app = initializeApp({ projectId: project, apiKey: 'local' }, `${name}-${run}`);
  const auth = getAuth(app); connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });
  const db = getFirestore(app); connectFirestoreEmulator(db, '127.0.0.1', 8080);
  await signInWithEmailAndPassword(auth, email, password);
  return { uid: r.localId, email, name, db };
}

// ---------- Datos ----------
const coach = await user('entrenadora', ['ENTRENADOR']);
const pendingCoach = await user('entrenadora-sin-aprobar', ['ENTRENADOR']);
const otherCoach = await user('otra-entrenadora', ['ENTRENADOR']);
const player = await user('paula', ['JUGADOR']);
const guardian = await user('tutora', ['PADRE / TUTOR']);
const admin = await user('admin', []);
for (const c of [coach, otherCoach]) await seed(`coachApprovals/${c.uid}`, { approved: true });
await seed(`admins/${admin.uid}`, { since: new Date() });
const team = `eq-${run}`, team2 = `eq2-${run}`, team3 = `eq3-${run}`;
await seed(`teams/${team}`, { createdBy: coach.uid, name: 'Halcones', type: 'EQUIPO', categories: ['SUB-12'] });
await seed(`teams/${team2}`, { createdBy: pendingCoach.uid, name: 'Pendiente', type: 'EQUIPO', categories: ['SUB-12'] });
await seed(`teams/${team3}`, { createdBy: otherCoach.uid, name: 'Águilas', type: 'EQUIPO', categories: ['SUB-12'] });
await seed(`teamMemberships/${team}_${player.uid}`, { teamId: team, userId: player.uid, playerName: 'Paula', category: 'SUB-12' });
await seed(`guardianLinks/${player.uid}_${guardian.uid}`, { playerId: player.uid, guardianId: guardian.uid, inviteId: 'x', status: 'ACTIVE' });
const now = Date.now();
const fixture = (teamId, ownerId, kickoff) => ({ teamId, ownerId, category: 'SUB-12', opponent: 'Rival FC',
  kickoff: new Date(kickoff), responseDeadline: new Date(kickoff - 60e3), updatedAt: new Date() });
const past = `m-past-${run}`, future = `m-future-${run}`, pendingMatch = `m-pend-${run}`, other = `m-other-${run}`;
await seed(`matchFixtures/${past}`, { ...fixture(team, coach.uid, now - 3 * 3600e3), endedAt: new Date(now - 3600e3), endedBy: coach.uid });
await seed(`matchFixtures/${future}`, fixture(team, coach.uid, now + 3600e3));
await seed(`matchFixtures/${pendingMatch}`, fixture(team2, pendingCoach.uid, now - 3 * 3600e3));
await seed(`matchFixtures/${other}`, fixture(team3, otherCoach.uid, now - 3 * 3600e3));
await seed(`matchCallupPlayers/${past}_${player.uid}`, { matchId: past, teamId: team, ownerId: coach.uid, playerId: player.uid, selected: true, updatedAt: new Date() });

let count = 0, failures = 0;
const out = (label, ok, detail = '') => { count++; if (!ok) failures++; console.log(`${ok ? 'PASS' : 'FAIL'} ${count}. ${label}${detail ? ': ' + detail : ''}`); };
const code = (p) => p.then(() => 'OK', (e) => e.code ?? e.message ?? String(e));
const expectOk = async (label, p) => { const c = await code(p); out(label, c === 'OK', c); };
const expectDenied = async (label, p) => { const c = await code(p); out(label, c === 'permission-denied', c); };

// ---------- Réplica de MatchSummaryRepository ----------
const S = (u, matchId) => doc(u.db, 'matchSummaries', matchId);
const AI = 'Los Halcones ganaron 2-1 con goles de Paula en el minuto 12 y el 70.';
const draftFields = (u, aiDraft = AI, extra = {}) => ({ aiDraft, text: aiDraft, model: 'gemini-3.8-flash',
  generatedAt: serverTimestamp(), updatedBy: u.uid, updatedAt: serverTimestamp(), ...extra });
const create = (u, matchId, teamId, extra = {}) => setDoc(S(u, matchId), { matchId, teamId, status: 'DRAFT', ...draftFields(u), ...extra });
const regenerate = (u, matchId, aiDraft, extra = {}) => updateDoc(S(u, matchId), draftFields(u, aiDraft, extra));
const saveText = (u, matchId, text, extra = {}) => updateDoc(S(u, matchId), { text, updatedBy: u.uid, updatedAt: serverTimestamp(), ...extra });
const approve = (u, matchId, text, extra = {}) => updateDoc(S(u, matchId), { text, status: 'APPROVED', approvedBy: u.uid,
  approvedAt: serverTimestamp(), updatedBy: u.uid, updatedAt: serverTimestamp(), ...extra });
const read = (u, matchId) => getDoc(S(u, matchId));

// ---------- Lectura sin resumen ----------
console.log('— Sin resumen todavía');
await expectOk('dueña ve que su partido aún no tiene resumen', read(coach, past));
await expectOk('admin ve que el partido aún no tiene resumen', read(admin, past));
await expectDenied('jugador convocado no lee el resumen (ni su ausencia)', read(player, past));
await expectDenied('entrenadora ajena no lee el resumen', read(otherCoach, past));

// ---------- Crear (US-23) ----------
console.log('— Crear borrador');
await expectDenied('dueña no crea resumen de un partido que no empezó', create(coach, future, team));
await expectDenied('entrenadora dueña SIN aprobar no crea resumen', create(pendingCoach, pendingMatch, team2));
await expectDenied('entrenadora ajena aprobada no crea resumen de otro equipo', create(otherCoach, past, team));
await expectDenied('entrenadora ajena no lo crea poniendo su equipo en un partido ajeno', create(otherCoach, past, team3));
await expectDenied('jugador no crea resumen', create(player, past, team));
await expectDenied('admin no crea resumen', create(admin, past, team));
await expectDenied('no se crea con text distinto de aiDraft', create(coach, past, team, { text: 'Otro texto' }));
await expectDenied('no se crea ya aprobado', create(coach, past, team, { status: 'APPROVED' }));
await expectDenied('no se crea con campos de más', create(coach, past, team, { category: 'SUB-12' }));
await expectDenied('no se crea con generatedAt inventado', create(coach, past, team, { generatedAt: Timestamp.fromMillis(now - 86400e3) }));
await expectDenied('no se crea con aiDraft vacío', create(coach, past, team, { aiDraft: '', text: '' }));
await expectOk('dueña aprobada crea el borrador de la IA (partido iniciado)', create(coach, past, team));

// ---------- Lectura con resumen ----------
console.log('— Lectura');
await expectOk('dueña lee el resumen', read(coach, past));
await expectOk('admin lee el resumen', read(admin, past));
await expectDenied('jugador convocado no lee el resumen', read(player, past));
await expectDenied('tutor ACTIVE no lee el resumen', read(guardian, past));
await expectDenied('entrenadora ajena no lee el resumen', read(otherCoach, past));

// ---------- Editar y volver a generar en DRAFT (US-24 #2) ----------
console.log('— Borrador');
await expectOk('dueña edita el texto del borrador', saveText(coach, past, 'Los Halcones ganaron 2-1. Paula marcó dos goles.'));
await expectDenied('aiDraft no se edita junto con el texto', saveText(coach, past, 'Texto', { aiDraft: 'IA cambiada' }));
await expectDenied('aiDraft no cambia sin volver a generar (sin generatedAt)', updateDoc(S(coach, past), { aiDraft: 'IA cambiada', text: 'IA cambiada', updatedBy: coach.uid, updatedAt: serverTimestamp() }));
await expectDenied('volver a generar exige text == aiDraft', regenerate(coach, past, 'Nuevo borrador', { text: 'Otro' }));
await expectOk('dueña vuelve a generar mientras está en DRAFT', regenerate(coach, past, AI));
await expectOk('dueña edita otra vez el texto', saveText(coach, past, 'Versión revisada: los Halcones ganaron 2-1.'));
await expectDenied('texto vacío no se guarda', saveText(coach, past, ''));
await expectDenied('texto de más de 4000 caracteres no se guarda', saveText(coach, past, 'a'.repeat(4001)));
await expectDenied('no se cambia el equipo del resumen', saveText(coach, past, 'Texto', { teamId: team3 }));
await expectDenied('updatedBy debe ser quien edita', saveText(coach, past, 'Texto', { updatedBy: admin.uid }));
await expectDenied('admin no edita', saveText(admin, past, 'Texto del admin'));
await expectDenied('jugador no edita', saveText(player, past, 'Texto del jugador'));
await expectDenied('entrenadora ajena no edita', saveText(otherCoach, past, 'Texto ajeno'));

// ---------- Aprobar (US-24 #3, #4 y #5) ----------
console.log('— Aprobar');
const FINAL = 'Versión final: los Halcones ganaron 2-1 con dos goles de Paula.';
await expectDenied('admin no aprueba', approve(admin, past, FINAL));
await expectDenied('approvedBy debe ser quien aprueba', approve(coach, past, FINAL, { approvedBy: admin.uid }));
await expectDenied('approvedAt debe ser la hora del servidor', approve(coach, past, FINAL, { approvedAt: Timestamp.fromMillis(now - 3600e3) }));
await expectDenied('al aprobar no se cambia aiDraft', approve(coach, past, FINAL, { aiDraft: FINAL }));
await expectOk('dueña aprueba con el texto final', approve(coach, past, FINAL));
const approved = (await read(coach, past)).data();
out('queda APPROVED, asociado a su partido, con la versión final y el borrador original de la IA',
  approved.status === 'APPROVED' && approved.matchId === past && approved.text === FINAL && approved.aiDraft === AI
  && approved.approvedBy === coach.uid && approved.approvedAt != null,
  `status=${approved.status} aiDraft=${approved.aiDraft === AI}`);

// ---------- APPROVED bloqueado ----------
console.log('— Aprobado');
await expectDenied('aprobado: no se edita el texto', saveText(coach, past, 'Cambio después de aprobar'));
await expectDenied('aprobado: no se vuelve a generar', regenerate(coach, past, 'Nuevo borrador'));
await expectDenied('aprobado: no vuelve a DRAFT', updateDoc(S(coach, past), { status: 'DRAFT', updatedBy: coach.uid, updatedAt: serverTimestamp() }));
await expectDenied('aprobado: no se aprueba de nuevo', approve(coach, past, 'Otra versión final'));
await expectDenied('aprobado: no se sobrescribe con set', create(coach, past, team));
await expectDenied('aprobado: el jugador no lo borra', deleteDoc(S(player, past)));
await expectDenied('aprobado: el admin no lo borra', deleteDoc(S(admin, past)));
await expectDenied('aprobado: la entrenadora ajena no lo borra', deleteDoc(S(otherCoach, past)));
await expectOk('aprobado: el admin lo sigue leyendo', read(admin, past));

// ---------- Cascada (MatchCleanup) ----------
console.log('— Cascada');
await expectOk('cancelar partido futuro: la dueña borra un resumen que no existe', deleteDoc(S(coach, future)));
await expectDenied('entrenadora ajena no borra el resumen (inexistente) de otro partido', deleteDoc(S(otherCoach, future)));
await expectOk('eliminar el equipo (US-03): la dueña borra el resumen antes que el partido', deleteDoc(S(coach, past)));

console.log(`\nRESULTADO: ${count - failures}/${count} OK${failures ? `, ${failures} FALLAN` : ''}`);
process.exit(failures ? 1 : 0);

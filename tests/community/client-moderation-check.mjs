// US-21 con el SDK CLIENTE: reportes de publicaciones, comentarios y avisos de prueba, lectura solo para
// moderación (también por collectionGroup), "Marcar como revisado", ocultar/restaurar con moderatedBy/moderatedAt
// (también avisos: ACTIVE <-> HIDDEN), sección "Ocultos", registro inmutable moderationActions, bloqueo de usuarios
// por el admin (blockedUsers), cancelación de avisos (US-20) y escritura sin conexión. Replica ModerationRepository.
//
// - Solo emulador: auth 127.0.0.1:9099 y firestore 127.0.0.1:8080, proyecto demo-sportpro.
// - Usa el SDK web `firebase` instalado en tests/rules/node_modules (se carga con createRequire).
// - Límite de 10 get()/exists(): el peor caso (reportar un comentario de una ACADEMIA con academyAccess:
//   post, teams academia, academyAccess, teams equipo, membresía, users y comentario = 7-8) se ejecuta aquí.
import { createRequire } from 'node:module';
const require = createRequire(new URL('../rules/package.json', import.meta.url));
const { initializeApp } = require('firebase/app');
const { getAuth, connectAuthEmulator, signInWithEmailAndPassword } = require('firebase/auth');
const { getFirestore, connectFirestoreEmulator, doc, collection, collectionGroup, query, where, setDoc, addDoc, getDoc,
  getDocs, updateDoc, deleteDoc, writeBatch, serverTimestamp, disableNetwork, enableNetwork, onSnapshot, Timestamp } = require('firebase/firestore');

const project = 'demo-sportpro';
const root = `http://127.0.0.1:8080/v1/projects/${project}/databases/(default)/documents`;
const authUrl = 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1';
const password = 'SportProLocal2026!';
const run = Date.now().toString(36);
const J = { 'Content-Type': 'application/json' };
const raw = async (url, method = 'GET', body) => (await fetch(url, { method, headers: { ...J, Authorization: 'Bearer owner' }, ...(body ? { body: JSON.stringify(body) } : {}) })).json();
const val = (v) => v instanceof Date ? { timestampValue: v.toISOString() } : Array.isArray(v) ? { arrayValue: { values: v.map(val) } }
  : typeof v === 'boolean' ? { booleanValue: v } : typeof v === 'number' ? { integerValue: String(v) }
  : typeof v === 'object' && v !== null ? { mapValue: { fields: Object.fromEntries(Object.entries(v).map(([k, x]) => [k, val(x)])) } } : { stringValue: v };
const seed = (path, data) => raw(`${root}/${path}`, 'PATCH', { fields: Object.fromEntries(Object.entries(data).filter(([, v]) => v !== undefined).map(([k, v]) => [k, val(v)])) });

async function user(name, roles, { first, last } = {}) {
  const email = `${name}-${run}@sportpro.test`;
  const r = await fetch(`${authUrl}/accounts:signUp?key=local`, { method: 'POST', headers: J, body: JSON.stringify({ email, password, returnSecureToken: true }) }).then((x) => x.json());
  await fetch(`${authUrl}/accounts:update`, { method: 'POST', headers: { ...J, Authorization: 'Bearer owner' }, body: JSON.stringify({ localId: r.localId, emailVerified: true }) });
  await seed(`users/${r.localId}`, { roles, firstName: first, lastName: last });
  const app = initializeApp({ projectId: project, apiKey: 'local' }, `${name}-${run}`);
  const auth = getAuth(app); connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });
  const db = getFirestore(app); connectFirestoreEmulator(db, '127.0.0.1', 8080);
  await signInWithEmailAndPassword(auth, email, password);
  return { uid: r.localId, email, name, db, display: first ? [first, last].filter(Boolean).join(' ') : 'Usuario SportPro' };
}

// ---------- Datos ----------
const coach = await user('entrenadora', ['ENTRENADOR'], { first: 'Carla', last: 'Ruiz' });
const pending = await user('entrenadora-pendiente', ['ENTRENADOR'], { first: 'Pia' });
const p1 = await user('paula', ['JUGADOR'], { first: 'Paula', last: 'Díaz' });
const p2 = await user('bea', ['JUGADOR'], { first: 'Bea' });
const noName = await user('sin-nombre', ['JUGADOR']);
const guardian = await user('tutora', ['PADRE / TUTOR'], { first: 'Tita' });
const outsider = await user('ajena', ['JUGADOR'], { first: 'Ajena' });
const moderator = await user('moderadora', ['JUGADOR'], { first: 'Mod' });
const admin = await user('admin', [], { first: 'Admin' });
const coach2 = await user('entrenadora-dos', ['ENTRENADOR'], { first: 'Dora' });
await seed(`coachApprovals/${coach.uid}`, { approved: true });
await seed(`coachApprovals/${coach2.uid}`, { approved: true });
await seed(`moderators/${moderator.uid}`, { since: new Date() });
await seed(`admins/${admin.uid}`, { since: new Date() });
const academy = `ac-${run}`, team = `eq-${run}`, otherTeam = `otro-${run}`;
await seed(`teams/${academy}`, { createdBy: coach.uid, name: 'Academia', type: 'ACADEMIA', categories: ['SUB-12'] });
await seed(`teams/${team}`, { createdBy: coach.uid, name: 'Halcones', type: 'EQUIPO', categories: ['SUB-12'], academyId: academy });
await seed(`teams/${otherTeam}`, { createdBy: pending.uid, name: 'Ajeno', type: 'EQUIPO', categories: ['SUB-12'] });
for (const p of [p1, p2, noName]) await seed(`teamMemberships/${team}_${p.uid}`, { teamId: team, userId: p.uid, playerName: p.name, category: 'SUB-12' });
await seed(`teamMemberships/${otherTeam}_${outsider.uid}`, { teamId: otherTeam, userId: outsider.uid, playerName: 'Ajena', category: 'SUB-12' });
await seed(`academyAccess/${academy}_${p1.uid}`, { academyId: academy, teamId: team, updatedAt: new Date() });
const postDoc = (id, visibility, extra = {}) => seed(`communityPosts/${id}`, { authorId: p2.uid, authorName: 'Bea', authorRole: 'JUGADOR',
  content: `Contenido ${id}`, visibility, createdAt: new Date(), active: true, moderated: false, ...extra });
const todos = `todos-${run}`, equipo = `equipo-${run}`, academia = `academia-${run}`, oculta = `oculta-${run}`;
await postDoc(todos, 'TODOS');
await postDoc(equipo, 'EQUIPO', { teamId: team });
await postDoc(academia, 'ACADEMIA', { teamId: academy, authorId: coach.uid, authorName: 'Carla Ruiz', authorRole: 'ENTRENADOR' });
await postDoc(oculta, 'TODOS', { moderated: true });
const notice = `aviso-${run}`;
await seed(`tryoutNotices/${notice}`, { authorId: coach.uid, authorName: 'Carla Ruiz', title: 'Prueba', description: 'Sub-12', status: 'ACTIVE', createdAt: new Date() });

let count = 0, failures = 0;
const out = (label, ok, detail = '') => { count++; if (!ok) failures++; console.log(`${ok ? 'PASS' : 'FAIL'} ${count}. ${label}${detail ? ': ' + detail : ''}`); };
const code = (p) => p.then(() => 'OK', (e) => e.code ?? e.message ?? String(e));
const expectOk = async (label, p) => { const c = await code(p); out(label, c === 'OK', c); };
const expectDenied = async (label, p) => { const c = await code(p); out(label, c === 'permission-denied', c); };
const size = (q) => getDocs(q).then((s) => `${s.size} docs`, (e) => e.code);
const checkQ = async (label, q, want) => { const r = await size(q); out(`${label} → ${want}`, r === want, r); };
const ofRun = (d) => String(d.get('postId') ?? d.get('noticeId') ?? '').endsWith(run);
const has = (q, id) => getDocs(q).then((s) => s.docs.some((d) => d.id === id), (e) => e.code);

// ---------- Réplica de ModerationRepository ----------
const target = (u, post, comment) => comment ? doc(u.db, 'communityPosts', post, 'comments', comment) : doc(u.db, 'communityPosts', post);
const reportRef = (u, post, comment, id = u.uid) => doc(comment ? collection(target(u, post, comment), 'reports') : collection(target(u, post), 'reports'), id);
const fields = (u, post, comment, reason = 'Contenido inapropiado') => ({ targetType: comment ? 'COMMENT' : 'POST', postId: post,
  ...(comment ? { commentId: comment } : {}), reporterId: u.uid, reporterName: u.display, reason, status: 'PENDING', createdAt: serverTimestamp() });
const report = (u, post, comment = null, extra = {}, id = u.uid) => setDoc(reportRef(u, post, comment, id), { ...fields(u, post, comment), ...extra });
const setHidden = (u, post, comment, hidden, extra = {}) => updateDoc(target(u, post, comment), { moderated: hidden, moderatedBy: u.uid, moderatedAt: serverTimestamp(), ...extra });
const review = (u, path, extra = {}) => updateDoc(doc(u.db, path), { status: 'REVIEWED', reviewedBy: u.uid, reviewedAt: serverTimestamp(), ...extra });
const pendingQ = (u) => query(collectionGroup(u.db, 'reports'), where('status', '==', 'PENDING'));
const hiddenPostsQ = (u) => query(collection(u.db, 'communityPosts'), where('moderated', '==', true));
const hiddenCommentsQ = (u) => query(collectionGroup(u.db, 'comments'), where('moderated', '==', true));
const comment = (u, post) => addDoc(collection(u.db, 'communityPosts', post, 'comments'), { authorId: u.uid, authorName: u.display, text: 'Comentario', createdAt: serverTimestamp(), moderated: false });

// ---------- 1. Reportar publicaciones ----------
console.log('\n--- 1. Reportar publicaciones ---');
await expectOk('jugadora reporta una publicación ajena (tipo, postId, nombre del perfil, motivo, PENDING)', report(p1, todos));
await expectDenied('un solo reporte por usuario y publicación (segundo set = update)', report(p1, todos, null, { reason: 'Spam' }));
await expectDenied('no reporta su propia publicación', report(p2, todos));
await expectOk('reporta una ACADEMIA con academyAccess (peor caso: 7 documentos)', report(p1, academia));
await expectDenied('no reporta una publicación de EQUIPO que no ve', report(outsider, equipo));
await expectDenied('no reporta una publicación oculta', report(p1, oculta));
await expectDenied('la tutora no reporta', report(guardian, todos));
await expectDenied('la entrenadora NO aprobada no reporta', report(pending, todos));
await expectOk('jugadora sin nombre reporta como "Usuario SportPro"', report(noName, todos));
await expectDenied('reporterName de otra persona', report(coach, todos, null, { reporterName: 'Bea' }));
await expectDenied('reporterName sacado del correo', report(coach, todos, null, { reporterName: coach.email.split('@')[0] }));
await expectDenied('"Usuario SportPro" si el perfil sí tiene nombre', report(coach, todos, null, { reporterName: 'Usuario SportPro' }));
await expectDenied('motivo vacío', report(coach, todos, null, { reason: '' }));
await expectDenied('motivo de 501 caracteres', report(coach, todos, null, { reason: 'x'.repeat(501) }));
await expectDenied('nace como REVIEWED', report(coach, todos, null, { status: 'REVIEWED' }));
await expectDenied('targetType COMMENT en una publicación', report(coach, todos, null, { targetType: 'COMMENT' }));
await expectDenied('commentId en un reporte de publicación', report(coach, todos, null, { commentId: 'x' }));
await expectDenied('postId de otra publicación', report(coach, todos, null, { postId: equipo }));
await expectDenied('reporterId de otra persona', report(coach, todos, null, { reporterId: p2.uid }));
await expectDenied('ID del documento de otra persona', report(coach, todos, null, {}, p2.uid));
await expectDenied('fecha del celular en vez del servidor', report(coach, todos, null, { createdAt: Timestamp.now() }));
await expectDenied('campo extra', report(coach, todos, null, { extra: 1 }));
await expectOk('entrenadora aprobada reporta con motivo de 500 caracteres', report(coach, todos, null, { reason: 'x'.repeat(500) }));

// ---------- 2. Reportar comentarios ----------
console.log('\n--- 2. Reportar comentarios ---');
let c2, c1, cAc;
await expectOk('Bea comenta en TODOS', comment(p2, todos).then((r) => { c2 = r.id; }));
await expectOk('Paula comenta en TODOS', comment(p1, todos).then((r) => { c1 = r.id; }));
await expectOk('la entrenadora comenta en su ACADEMIA', comment(coach, academia).then((r) => { cAc = r.id; }));
await expectOk('Paula reporta el comentario de Bea (con commentId)', report(p1, todos, c2));
await expectOk('Paula reporta un comentario de la ACADEMIA (peor caso: 8 documentos)', report(p1, academia, cAc));
await expectDenied('un solo reporte por usuario y comentario', report(p1, todos, c2, { reason: 'Spam' }));
await expectDenied('no reporta su propio comentario', report(p1, todos, c1));
await expectDenied('reporte de comentario sin commentId', setDoc(reportRef(coach, todos, c2), (({ commentId, ...rest }) => rest)(fields(coach, todos, c2))));
await expectDenied('commentId de otro comentario', report(coach, todos, c2, { commentId: c1 }));
await expectDenied('targetType POST en un comentario', report(coach, todos, c2, { targetType: 'POST' }));
await expectDenied('jugadora de otro equipo no reporta comentarios de EQUIPO ajeno', report(outsider, equipo, 'cualquiera'));
await expectDenied('la tutora no reporta comentarios', report(guardian, todos, c2));

// ---------- 3. Leer reportes ----------
console.log('\n--- 3. Leer reportes (solo moderador o admin) ---');
await expectDenied('quien reporta no lee su reporte por ID', getDoc(reportRef(p1, todos, null)));
await checkQ('jugadora: collectionGroup de reportes pendientes', pendingQ(p1), 'permission-denied');
await checkQ('jugadora: collectionGroup de sus propios reportes', query(collectionGroup(p1.db, 'reports'), where('reporterId', '==', p1.uid)), 'permission-denied');
await checkQ('autora: reportes de su publicación', collection(p2.db, 'communityPosts', todos, 'reports'), 'permission-denied');
await checkQ('tutora: collectionGroup de reportes', collectionGroup(guardian.db, 'reports'), 'permission-denied');
// Este run: publicaciones (Paula ×2, sin nombre, entrenadora) + comentarios (Paula ×2) = 6.
const modCount = await size(pendingQ(moderator));
const mine = await getDocs(pendingQ(moderator)).then((s) => s.docs.filter((d) => ofRun(d)).length, (e) => e.code);
out('moderadora: collectionGroup de pendientes (este run: 6)', mine === 6, `${mine} de ${modCount}`);
const adminMine = await getDocs(pendingQ(admin)).then((s) => s.docs.filter((d) => ofRun(d)).length, (e) => e.code);
out('admin: collectionGroup de pendientes (este run: 6)', adminMine === 6, String(adminMine));
await expectOk('moderadora lee un reporte por ID', getDoc(reportRef(moderator, todos, null, p1.uid)));

// ---------- 4. Marcar como revisado ----------
console.log('\n--- 4. Marcar como revisado ---');
const postReport = `communityPosts/${todos}/reports/${p1.uid}`;
const commentReport = `communityPosts/${todos}/comments/${c2}/reports/${p1.uid}`;
await expectDenied('una jugadora no marca como revisado', review(p1, postReport));
await expectDenied('reviewedBy de otra persona', review(moderator, postReport, { reviewedBy: admin.uid }));
await expectDenied('reviewedAt del celular', review(moderator, postReport, { reviewedAt: Timestamp.now() }));
await expectDenied('estado distinto de REVIEWED', review(moderator, postReport, { status: 'CERRADO' }));
await expectDenied('cambiar también el motivo', review(moderator, postReport, { reason: 'Spam' }));
await expectOk('moderadora marca como revisado (PENDING → REVIEWED)', review(moderator, postReport));
await expectDenied('no se vuelve a revisar ni a PENDING', updateDoc(doc(moderator.db, postReport), { status: 'PENDING' }));
await expectOk('admin marca como revisado un reporte de comentario', review(admin, commentReport));
const left = await getDocs(pendingQ(moderator)).then((s) => s.docs.filter((d) => ofRun(d)).length, (e) => e.code);
out('ya no aparecen en pendientes (6 → 4)', left === 4, String(left));
const reviewed = await getDoc(doc(moderator.db, postReport));
out('guarda reviewedBy = uid y reviewedAt', reviewed.get('reviewedBy') === moderator.uid && reviewed.get('reviewedAt') != null);

// ---------- 5. Ocultar y restaurar ----------
console.log('\n--- 5. Ocultar y restaurar ---');
await expectDenied('la autora no oculta su publicación', setHidden(p2, todos, null, true));
await expectDenied('una jugadora no oculta una publicación ajena', setHidden(p1, todos, null, true));
await expectDenied('ocultar sin moderatedBy/moderatedAt (contrato anterior)', updateDoc(target(moderator, todos), { moderated: true }));
await expectDenied('moderatedBy de otra persona', setHidden(moderator, todos, null, true, { moderatedBy: admin.uid }));
await expectDenied('moderatedAt del celular', setHidden(moderator, todos, null, true, { moderatedAt: Timestamp.now() }));
await expectDenied('ocultar y cambiar el contenido a la vez', setHidden(moderator, todos, null, true, { content: 'otro' }));
await expectDenied('"restaurar" algo ya visible (sin cambio)', setHidden(moderator, todos, null, false));
await expectOk('moderadora oculta la publicación', setHidden(moderator, todos, null, true));
await expectDenied('ocultar algo ya oculto', setHidden(moderator, todos, null, true));
await expectDenied('un tercero ya no la lee por ID', getDoc(target(p1, todos)));
out('un tercero no la recibe en el feed', (await has(query(collection(p1.db, 'communityPosts'), where('visibility', '==', 'TODOS'), where('active', '==', true), where('moderated', '==', false)), todos)) === false);
const authorView = await getDoc(target(p2, todos)).then((d) => d.get('moderated'), (e) => e.code);
out('la autora la ve (oculta → "Ocultada por moderación")', authorView === true, String(authorView));
out('moderadora la ve en "Ocultos"', (await has(hiddenPostsQ(moderator), todos)) === true);
await checkQ('jugadora no consulta las ocultas', hiddenPostsQ(p1), 'permission-denied');
const hiddenBy = await getDoc(target(moderator, todos));
out('guarda moderatedBy = uid y moderatedAt', hiddenBy.get('moderatedBy') === moderator.uid && hiddenBy.get('moderatedAt') != null);
await expectDenied('una jugadora no restaura', setHidden(p1, todos, null, false));
await expectOk('el admin restaura la publicación', setHidden(admin, todos, null, false));
await expectOk('un tercero vuelve a leerla', getDoc(target(p1, todos)));
out('moderatedBy pasa a ser el admin', (await getDoc(target(admin, todos))).get('moderatedBy') === admin.uid);

await expectDenied('ocultar comentario sin moderatedBy/moderatedAt', updateDoc(target(moderator, todos, c2), { moderated: true }));
await expectOk('moderadora oculta el comentario de Bea', setHidden(moderator, todos, c2, true));
await expectDenied('un tercero no lee el comentario oculto', getDoc(target(p1, todos, c2)));
await expectOk('la autora lee su comentario oculto', getDoc(target(p2, todos, c2)));
out('moderadora lo ve en "Ocultos" (collectionGroup comments)', (await has(hiddenCommentsQ(moderator), c2)) === true);
out('admin también lo ve en "Ocultos"', (await has(hiddenCommentsQ(admin), c2)) === true);
await checkQ('jugadora: collectionGroup de comentarios ocultos', hiddenCommentsQ(p1), 'permission-denied');
await checkQ('moderadora lista los ocultos de la publicación', query(collection(moderator.db, 'communityPosts', todos, 'comments'), where('moderated', '==', true)), '1 docs');
await checkQ('jugadora no lista los ocultos de la publicación', query(collection(p1.db, 'communityPosts', todos, 'comments'), where('moderated', '==', true)), 'permission-denied');
await expectDenied('una jugadora no restaura el comentario', setHidden(p1, todos, c2, false));
await expectOk('moderadora restaura el comentario', setHidden(moderator, todos, c2, false));
await expectOk('un tercero vuelve a leerlo', getDoc(target(p1, todos, c2)));

// ---------- 6. Avisos (US-20) ----------
console.log('\n--- 6. Cancelar avisos (US-20) ---');
const cancel = (u, extra = {}) => updateDoc(doc(u.db, 'tryoutNotices', notice), { status: 'CANCELLED', cancelledAt: serverTimestamp(), cancelledBy: u.uid, ...extra });
await expectDenied('una jugadora no cancela un aviso ajeno', cancel(p1));
await expectDenied('moderadora con cancelledBy de otra persona', cancel(moderator, { cancelledBy: coach.uid }));
await expectOk('moderadora cancela el aviso (quién y cuándo)', cancel(moderator));

// ---------- 7. Sin conexión ----------
console.log('\n--- 7. Sin conexión ---');
// Como la app: el listener ya está abierto (documento en caché) cuando se pierde la conexión.
const offlineRef = target(moderator, equipo);
let pendingSeen = null, firstSnap;
const loaded = new Promise((r) => { firstSnap = r; });
const unsub = onSnapshot(offlineRef, { includeMetadataChanges: true }, (s) => {
  firstSnap();
  if (pendingSeen === null && s.get('moderated') === true) pendingSeen = s.metadata.hasPendingWrites;
}, () => {});
await loaded;
await disableNetwork(moderator.db);
const write = setHidden(moderator, equipo, null, true);
await new Promise((r) => setTimeout(r, 300));
out('sin conexión se oculta al instante con "Pendiente de sincronizar" (hasPendingWrites)', pendingSeen === true, String(pendingSeen));
await enableNetwork(moderator.db);
await expectOk('al reconectar el servidor lo confirma', write);
unsub();
await expectDenied('ya sincronizado: un tercero no la lee', getDoc(target(p1, equipo)));

// ---------- 8. Reportar avisos de prueba ----------
console.log('\n--- 8. Reportar avisos de prueba ---');
const notice2 = `aviso2-${run}`;
await seed(`tryoutNotices/${notice2}`, { authorId: coach.uid, authorName: 'Carla Ruiz', title: 'Prueba 2', description: 'Sub-15', status: 'ACTIVE', createdAt: new Date() });
const tryoutReportRef = (u, n, id = u.uid) => doc(u.db, 'tryoutNotices', n, 'reports', id);
const tryoutReport = (u, n = notice2, extra = {}, id = u.uid) => setDoc(tryoutReportRef(u, n, id), { targetType: 'TRYOUT', noticeId: n,
  reporterId: u.uid, reporterName: u.display, reason: 'Información falsa', status: 'PENDING', createdAt: serverTimestamp(), ...extra });
await expectOk('jugadora reporta un aviso ajeno con motivo', tryoutReport(p1));
await expectDenied('un solo reporte por usuario y aviso', tryoutReport(p1, notice2, { reason: 'Spam' }));
await expectDenied('la autora no reporta su propio aviso', tryoutReport(coach));
await expectDenied('la tutora no reporta avisos', tryoutReport(guardian));
await expectDenied('la entrenadora NO aprobada no reporta avisos', tryoutReport(pending));
await expectDenied('no se reporta un aviso cancelado', tryoutReport(p2, notice));
await expectDenied('targetType distinto de TRYOUT', tryoutReport(p2, notice2, { targetType: 'POST' }));
await expectDenied('noticeId de otro aviso', tryoutReport(p2, notice2, { noticeId: notice }));
await expectDenied('reporterName de otra persona', tryoutReport(p2, notice2, { reporterName: 'Paula Díaz' }));
await expectDenied('motivo vacío', tryoutReport(p2, notice2, { reason: '' }));
await expectDenied('nace como REVIEWED', tryoutReport(p2, notice2, { status: 'REVIEWED' }));
await expectDenied('ID del documento de otra persona', tryoutReport(p2, notice2, {}, p1.uid));
await expectOk('otra jugadora también lo reporta', tryoutReport(p2));
await expectDenied('quien reporta no lee su reporte del aviso', getDoc(tryoutReportRef(p1, notice2)));
await expectOk('moderadora lee el reporte del aviso', getDoc(tryoutReportRef(moderator, notice2, p1.uid)));
const tryoutPending = await getDocs(pendingQ(moderator)).then((s) => s.docs.filter((d) => d.get('noticeId') === notice2).length, (e) => e.code);
out('los reportes del aviso salen en el collectionGroup de pendientes (2)', tryoutPending === 2, String(tryoutPending));
await expectDenied('una jugadora no marca como revisado el reporte del aviso', review(p1, `tryoutNotices/${notice2}/reports/${p2.uid}`));
await expectOk('moderadora marca como revisado el reporte del aviso', review(moderator, `tryoutNotices/${notice2}/reports/${p2.uid}`));

// ---------- 9. Ocultar y restaurar avisos ----------
console.log('\n--- 9. Ocultar y restaurar avisos ---');
const noticeRef = (u, n = notice2) => doc(u.db, 'tryoutNotices', n);
const hideNotice = (u, status, extra = {}) => updateDoc(noticeRef(u), { status, moderatedBy: u.uid, moderatedAt: serverTimestamp(), ...extra });
const activeQ = (u) => query(collection(u.db, 'tryoutNotices'), where('status', '==', 'ACTIVE'));
const hiddenNoticesQ = (u) => query(collection(u.db, 'tryoutNotices'), where('status', '==', 'HIDDEN'));
await expectDenied('una jugadora no oculta un aviso', hideNotice(p1, 'HIDDEN'));
await expectDenied('la autora no oculta su aviso', hideNotice(coach, 'HIDDEN'));
await expectDenied('moderatedAt del celular', hideNotice(moderator, 'HIDDEN', { moderatedAt: Timestamp.now() }));
await expectDenied('moderatedBy de otra persona', hideNotice(moderator, 'HIDDEN', { moderatedBy: admin.uid }));
await expectDenied('ocultar y cambiar el título a la vez', hideNotice(moderator, 'HIDDEN', { title: 'otro' }));
await expectDenied('pasar a un estado inventado', hideNotice(moderator, 'BORRADO'));
await expectOk('moderadora oculta el aviso (ACTIVE -> HIDDEN, no se borra)', hideNotice(moderator, 'HIDDEN'));
await expectDenied('un tercero ya no lee el aviso oculto', getDoc(noticeRef(p1)));
out('no aparece en los vigentes', (await has(activeQ(p1), notice2)) === false);
await expectOk('la autora lo sigue leyendo', getDoc(noticeRef(coach)));
out('moderadora lo ve en "Ocultos" (status == HIDDEN)', (await has(hiddenNoticesQ(moderator), notice2)) === true);
await checkQ('una jugadora no consulta los avisos ocultos', hiddenNoticesQ(p1), 'permission-denied');
await expectDenied('no se reporta un aviso oculto', tryoutReport(outsider));
await expectDenied('la autora no cancela un aviso oculto', updateDoc(noticeRef(coach), { status: 'CANCELLED', cancelledAt: serverTimestamp(), cancelledBy: coach.uid }));
await expectOk('el admin restaura el aviso (HIDDEN -> ACTIVE)', hideNotice(admin, 'ACTIVE'));
out('vuelve a los vigentes', (await has(activeQ(p1), notice2)) === true);
await expectDenied('nadie borra un aviso', deleteDoc(noticeRef(admin)));

// ---------- 10. Registro inmutable de acciones ----------
console.log('\n--- 10. Registro de acciones (moderationActions) ---');
const A = (u) => collection(u.db, 'moderationActions');
const action = (u, extra = {}) => ({ action: 'HIDE', targetType: 'POST', targetPath: `communityPosts/${todos}`, targetUserId: p2.uid,
  reason: 'Contenido inapropiado', reportCount: 2, actorId: u.uid, createdAt: serverTimestamp(), ...extra });
let logId;
await expectOk('moderadora registra una acción (quién, cuándo, motivo y acción)', addDoc(A(moderator), action(moderator)).then((r) => { logId = r.id; }));
await expectOk('admin registra "Marcar como revisado"', addDoc(A(admin), action(admin, { action: 'REVIEW' })));
await expectOk('moderadora registra un aviso oculto', addDoc(A(moderator), action(moderator, { targetType: 'TRYOUT', targetPath: `tryoutNotices/${notice2}` })));
await expectDenied('una jugadora no registra acciones', addDoc(A(p1), action(p1)));
await expectDenied('actorId de otra persona', addDoc(A(moderator), action(moderator, { actorId: admin.uid })));
await expectDenied('createdAt del celular', addDoc(A(moderator), action(moderator, { createdAt: Timestamp.now() })));
await expectDenied('sin motivo', addDoc(A(moderator), action(moderator, { reason: '' })));
await expectDenied('acción inventada', addDoc(A(moderator), action(moderator, { action: 'DELETE' })));
await expectDenied('campo extra', addDoc(A(moderator), action(moderator, { extra: 1 })));
await expectDenied('la moderadora no registra un bloqueo (solo admin)', addDoc(A(moderator), action(moderator, { action: 'BLOCK', targetType: 'USER', targetPath: `blockedUsers/${p2.uid}` })));
await expectDenied('bloqueo sobre una publicación (debe ser USER)', addDoc(A(admin), action(admin, { action: 'BLOCK' })));
await expectDenied('ocultar con targetType USER', addDoc(A(admin), action(admin, { targetType: 'USER' })));
await expectDenied('nadie edita una acción (ni la moderadora)', updateDoc(doc(moderator.db, 'moderationActions', logId), { reason: 'otro' }));
await expectDenied('nadie borra una acción (ni el admin)', deleteDoc(doc(admin.db, 'moderationActions', logId)));
await expectOk('moderadora lee el registro', getDoc(doc(moderator.db, 'moderationActions', logId)));
await expectDenied('una jugadora no lee el registro', getDoc(doc(p1.db, 'moderationActions', logId)));
{
  // Como la app: ocultar + registro en el mismo batch (atómico).
  const batch = writeBatch(moderator.db);
  batch.update(target(moderator, academia), { moderated: true, moderatedBy: moderator.uid, moderatedAt: serverTimestamp() });
  batch.set(doc(A(moderator)), action(moderator, { targetPath: `communityPosts/${academia}`, targetUserId: coach.uid }));
  await expectOk('ocultar y registrar en un solo batch', batch.commit());
  const restore = writeBatch(moderator.db);
  restore.update(target(moderator, academia), { moderated: false, moderatedBy: moderator.uid, moderatedAt: serverTimestamp() });
  restore.set(doc(A(moderator)), action(moderator, { action: 'RESTORE', targetPath: `communityPosts/${academia}`, targetUserId: coach.uid }));
  await expectOk('restaurar y registrar en un solo batch', restore.commit());
}

// ---------- 11. Bloquear y desbloquear (solo admin) ----------
console.log('\n--- 11. Bloquear y desbloquear ---');
const blockRef = (u, uid) => doc(u.db, 'blockedUsers', uid);
const blockData = (u, uid, extra = {}) => ({ userId: uid, userName: 'Bea', reason: 'Reportes reiterados', blockedBy: u.uid, blockedAt: serverTimestamp(), ...extra });
const block = (u, uid) => {
  const b = writeBatch(u.db);
  b.set(blockRef(u, uid), blockData(u, uid));
  b.set(doc(A(u)), action(u, { action: 'BLOCK', targetType: 'USER', targetPath: `blockedUsers/${uid}`, targetUserId: uid, reason: 'Reportes reiterados' }));
  return b.commit();
};
await expectDenied('la moderadora no bloquea', setDoc(blockRef(moderator, p2.uid), blockData(moderator, p2.uid)));
await expectDenied('una jugadora no bloquea', setDoc(blockRef(p1, p2.uid), blockData(p1, p2.uid)));
await expectDenied('el admin no se bloquea a sí mismo', setDoc(blockRef(admin, admin.uid), blockData(admin, admin.uid)));
await expectDenied('blockedAt del celular', setDoc(blockRef(admin, p2.uid), blockData(admin, p2.uid, { blockedAt: Timestamp.now() })));
await expectDenied('blockedBy de otra persona', setDoc(blockRef(admin, p2.uid), blockData(admin, p2.uid, { blockedBy: moderator.uid })));
await expectDenied('sin motivo', setDoc(blockRef(admin, p2.uid), blockData(admin, p2.uid, { reason: '' })));
await expectDenied('userId distinto del ID del documento', setDoc(blockRef(admin, p2.uid), blockData(admin, p2.uid, { userId: p1.uid })));
await expectOk('el admin bloquea a Bea (bloqueo + registro en un batch)', block(admin, p2.uid));
await expectOk('el admin bloquea a una entrenadora aprobada', block(admin, coach2.uid));
await expectOk('Bea lee su propio bloqueo (aviso en la app)', getDoc(blockRef(p2, p2.uid)));
await expectDenied('otra jugadora no lee el bloqueo de Bea', getDoc(blockRef(p1, p2.uid)));
await expectOk('la moderadora lista los bloqueados', getDocs(collection(moderator.db, 'blockedUsers')));
await checkQ('una jugadora no lista los bloqueados', collection(p1.db, 'blockedUsers'), 'permission-denied');
await expectDenied('nadie edita un bloqueo (ni el admin)', updateDoc(blockRef(admin, p2.uid), { reason: 'otro' }));
// Lo que una cuenta bloqueada ya no puede hacer (reglas, no solo la app).
const newPost = (u, extra = {}) => addDoc(collection(u.db, 'communityPosts'), { authorId: u.uid, authorName: u.display, authorRole: 'JUGADOR',
  content: 'Hola', visibility: 'TODOS', createdAt: serverTimestamp(), active: true, moderated: false, ...extra });
const like = (u, post) => setDoc(doc(u.db, 'communityPosts', post, 'likes', u.uid), { userId: u.uid, createdAt: serverTimestamp() });
const newNotice = (u) => addDoc(collection(u.db, 'tryoutNotices'), { authorId: u.uid, authorName: u.display, title: 'Prueba', description: 'Abierta',
  status: 'ACTIVE', createdAt: serverTimestamp() });
const notice3 = `aviso3-${run}`;
await seed(`tryoutNotices/${notice3}`, { authorId: coach.uid, authorName: 'Carla Ruiz', title: 'Prueba 3', description: 'Sub-17', status: 'ACTIVE', createdAt: new Date() });
await expectDenied('bloqueada: no publica', newPost(p2));
await expectDenied('bloqueada: no comenta', comment(p2, todos));
await expectDenied('bloqueada: no da "Me gusta"', like(p2, todos));
await expectDenied('bloqueada: no reporta una publicación', report(p2, academia));
await expectDenied('bloqueada: no reporta un comentario', report(p2, todos, c1));
await expectDenied('bloqueada: no reporta un aviso', tryoutReport(p2, notice3));
await expectDenied('entrenadora aprobada bloqueada: no publica avisos', newNotice(coach2));
await expectOk('bloqueada: sigue leyendo publicaciones', getDoc(target(p2, todos)));
await expectOk('una jugadora no bloqueada sí da "Me gusta"', like(p1, todos));
await expectOk('una entrenadora no bloqueada sí publica avisos', newNotice(coach));
await expectDenied('la moderadora no desbloquea', deleteDoc(blockRef(moderator, p2.uid)));
{
  const b = writeBatch(admin.db);
  b.delete(blockRef(admin, p2.uid));
  b.set(doc(A(admin)), action(admin, { action: 'UNBLOCK', targetType: 'USER', targetPath: `blockedUsers/${p2.uid}`, targetUserId: p2.uid, reason: 'Revisado con el club' }));
  await expectOk('el admin desbloquea a Bea (borrado + registro en un batch)', b.commit());
}
await expectOk('desbloqueada: vuelve a comentar', comment(p2, todos));
await expectOk('desbloqueada: vuelve a reportar un aviso', tryoutReport(p2, notice3));
await expectOk('desbloqueada: vuelve a publicar', newPost(p2));

console.log(failures === 0 ? `\nUS-21 moderation client flow verified in demo-sportpro only: ${count} de ${count} OK.` : `\n${failures} de ${count} comprobaciones fallidas.`);
process.exit(failures === 0 ? 0 : 1);

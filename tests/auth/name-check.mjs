// Reglas del perfil de cuenta con Auth y Firestore locales; no toca Firebase de producción.
import assert from 'node:assert/strict';

const project = 'demo-sportpro';
const documents = `http://127.0.0.1:8080/v1/projects/${project}/databases/(default)/documents`;
const auth = 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1';

async function request(url, body, token = 'owner', method = 'POST') {
  const response = await fetch(url, {
    method,
    headers: {'Content-Type': 'application/json', ...(token ? {Authorization: `Bearer ${token}`} : {})},
    ...(body === undefined ? {} : {body: JSON.stringify(body)})
  });
  return {status: response.status, body: await response.json()};
}

function value(item) {
  if (Array.isArray(item)) return {arrayValue: {values: item.map(value)}};
  if (typeof item === 'boolean') return {booleanValue: item};
  return {stringValue: item};
}
function fields(items) {
  return Object.fromEntries(Object.entries(items).map(([key, item]) => [key, value(item)]));
}
async function write(path, data, token = 'owner', mask = undefined) {
  const name = `projects/${project}/databases/(default)/documents/${path}`;
  return request(`${documents}:commit`, {
    writes: [{update: {name, fields: fields(data)}, ...(mask ? {updateMask: {fieldPaths: mask}} : {})}]
  }, token);
}
async function account(email) {
  const result = await request(`${auth}/accounts:signUp?key=local`, {
    email, password: 'SportProLocal2026!', returnSecureToken: true
  }, null);
  assert.equal(result.status, 200, JSON.stringify(result.body));
  return {id: result.body.localId, token: result.body.idToken, email};
}

const owner = await account('perfil.entrenador@sportpro.test');
const other = await account('perfil.otro@sportpro.test');
for (const user of [owner, other]) {
  const seeded = await write(`users/${user.id}`, {
    email: user.email, roles: ['ENTRENADOR'], profileComplete: true
  });
  assert.equal(seeded.status, 200, JSON.stringify(seeded.body));
}

const path = `users/${owner.id}`;
const update = (firstName, lastName, token) => write(path, {firstName, lastName}, token, ['firstName', 'lastName']);
assert.equal((await update('Brayan', 'Huamani', owner.token)).status, 200, 'owner edits own name');
assert.equal((await update('Intruso', 'Otro', other.token)).status, 403, 'other user cannot edit name');
assert.equal((await update('X'.repeat(101), 'Huamani', owner.token)).status, 403, 'length limit enforced');
assert.equal((await update('Anonimo', 'Otro', null)).status, 403, 'anonymous edit denied');

const saved = await request(`${documents}/${path}`, undefined, owner.token, 'GET');
assert.equal(saved.status, 200, JSON.stringify(saved.body));
assert.equal(saved.body.fields.firstName.stringValue, 'Brayan');
assert.equal(saved.body.fields.lastName.stringValue, 'Huamani');
assert.equal(saved.body.fields.email.stringValue, owner.email);
assert.equal(saved.body.fields.roles.arrayValue.values[0].stringValue, 'ENTRENADOR');
console.log('PASS nombre propio editable; permisos, correo y rol preservados; accesos ajenos rechazados');

const player = await account('perfil.jugador@sportpro.test');
assert.equal((await write(`users/${player.id}`, {
  email: player.email, roles: ['JUGADOR'], profileComplete: true
})).status, 200);
assert.equal((await write('teams/profile-team', {
  name: 'Equipo de perfil', type: 'EQUIPO', createdBy: owner.id, categories: ['SUB-15']
})).status, 200);
const membershipPath = `teamMemberships/profile-team_${player.id}`;
assert.equal((await write(membershipPath, {
  teamId: 'profile-team', userId: player.id, playerName: 'Nombre anterior', category: 'SUB-15'
})).status, 200);
const pathOf = path => `projects/${project}/databases/(default)/documents/${path}`;
const batch = await request(`${documents}:commit`, {writes: [
  {update: {name: pathOf(`users/${player.id}`), fields: fields({firstName: 'María', lastName: 'Rojas'})},
    updateMask: {fieldPaths: ['firstName', 'lastName']}},
  {update: {name: pathOf(`playerProfiles/${player.id}`), fields: fields({fullName: 'María Rojas', updatedBy: player.id})},
    updateTransforms: [{fieldPath: 'updatedAt', setToServerValue: 'REQUEST_TIME'}]},
  {update: {name: pathOf(membershipPath), fields: fields({playerName: 'María Rojas'})},
    updateMask: {fieldPaths: ['playerName']}}
]}, player.token);
assert.equal(batch.status, 200, JSON.stringify(batch.body));
assert.equal((await write(membershipPath, {playerName: 'Nombre falso'}, player.token, ['playerName'])).status, 403);
const roster = await request(`${documents}/${membershipPath}`, undefined, player.token, 'GET');
const sport = await request(`${documents}/playerProfiles/${player.id}`, undefined, player.token, 'GET');
assert.equal(roster.body.fields.playerName.stringValue, 'María Rojas');
assert.equal(sport.body.fields.fullName.stringValue, 'María Rojas');
console.log('PASS nombre del jugador sincronizado entre cuenta, perfil deportivo y plantilla');

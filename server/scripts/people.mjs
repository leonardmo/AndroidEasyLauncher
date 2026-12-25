#!/usr/bin/env node
// Who may call. Run by the helper on the computer.
//   node server/scripts/people.mjs add caller-1      makes the personal link of one person (again: a new one, the old one ends)
//   node server/scripts/people.mjs tablet            makes the key of the tablet
//   node server/scripts/people.mjs family            makes the one link everybody has for the family's room (again: a new one)
//   node server/scripts/people.mjs remove caller-1
//   node server/scripts/people.mjs list
// Links and keys are written to ../EinfachStart-private/calls.json beside the repository, never into it. The server only gets
// hashes, and ids without names: who "caller-1" is stands on the tablet.
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { authOf, hashOf, newSecret } from '../public/keys.js'

const [what, id = ['tablet', 'family'].includes(what) ? what : ''] = process.argv.slice(2)
const file = process.env.EINFACH_CALLS || path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../EinfachStart-private/calls.json')
const mine = JSON.parse(fs.readFileSync(file, 'utf8')) // { url, admin, keys: { id: secret } }
const ask = async (method, body) => {
  const r = await fetch(mine.url + '/api/keys', { method, body: body && JSON.stringify(body), headers: { Authorization: 'Bearer ' + mine.admin } })
  if (!r.ok) { console.error(`${r.status} ${await r.text()}`); process.exit(1) }
  return r.json()
}
const save = () => fs.writeFileSync(file, JSON.stringify(mine, null, 2) + '\n', { mode: 0o600 })

if (what === 'list') console.log(await ask('GET'))
else if (['add', 'tablet', 'family', 'remove'].includes(what) && /^[a-z0-9-]{1,40}$/.test(id)) {
  mine.keys ??= {}
  if (what === 'remove') { await ask('DELETE', { id }); delete mine.keys[id] }
  else {
    const secret = newSecret()
    await ask('PUT', { id, kind: what === 'add' ? 'person' : what, hash: await hashOf(await authOf(secret)) })
    mine.keys[id] = secret
  }
  save()
  console.log(what === 'add' ? `The link of ${id} is in ${file}: ${mine.url}/#<its key>` : what === 'family' ? `The link of the room is in ${file}: ${mine.url}/#f.<its key>` : 'ok')
} else { console.error('people.mjs add <id> | tablet | family | remove <id> | list'); process.exit(1) }

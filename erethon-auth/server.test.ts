import { test, expect, beforeAll, afterAll } from 'bun:test'
import { pbkdf2Sync } from 'node:crypto'
import { SQL } from 'bun'

// Needs an empty database: AUTH_TEST_OWNER_URL is its owner, README.md has the command.
const owner = process.env.AUTH_TEST_OWNER_URL
const player = '11111111-1111-1111-1111-111111111111', editor = '22222222-2222-2222-2222-222222222222'
const hash = (value:string) => new Bun.CryptoHasher('sha256').update(value).digest('hex')
let sql: SQL, server: any

const call = (path:string, init:RequestInit & {cookie?:string} = {}) => server.fetch(new Request('https://erethon.de' + path, {
  ...init, headers:{origin:'https://erethon.de', 'x-forwarded-host':'erethon.de', 'x-forwarded-for':'10.0.0.' + Math.floor(Math.random() * 250),
    ...(init.cookie ? {cookie:init.cookie} : {}), ...init.headers as any}}))
const post = (path:string, form:Record<string,string>, more:any = {}) => call(path, {method:'POST', body:new URLSearchParams(form), ...more})
const code = (id:string, value:string, minutes=10) => sql`insert into web_logins values (${id}, ${hash(value)}, now() + ${minutes} * interval '1 minute')
  on conflict (player_id) do update set code_hash = excluded.code_hash, expires_at = excluded.expires_at`
const login = async (id:string, value:string) => { await code(id, value); return (await post('/_auth/login', {code:value})).headers.get('set-cookie')!.split(';')[0] }

if (owner) {
  beforeAll(async () => {
    sql = new SQL(owner, {max:1})
    await sql.unsafe(`create table players (player_id uuid primary key, last_online timestamp, last_known_name varchar(16), web_password_hash text, web_session_version int default 0, web_role varchar(32));
      create role erethon_auth login password 'test'; create schema auth_docs;
      create view auth_docs.accounts as select player_id, last_known_name, web_password_hash, coalesce(web_session_version, 0) as version from players where web_role = 'EDITOR' and length(web_password_hash) > 0;
      grant usage on schema auth_docs to erethon_auth; grant select on auth_docs.accounts to erethon_auth;`)
    const setup = await Bun.file(import.meta.dir + '/players.sql').text()
    await sql.unsafe(setup)
    await sql.unsafe(setup)
    const salt = Buffer.alloc(16, 5)
    const stored = ['pbkdf2_sha256', 210000, salt.toString('base64'), pbkdf2Sync('team password', salt, 210000, 32, 'sha256').toString('base64')].join('$')
    await sql`insert into players values (${player}, now(), 'Steve', ${stored}, 0, null), (${editor}, now(), 'Alex', ${stored}, 0, 'EDITOR')`
    const url = new URL(owner)
    url.username = 'erethon_auth'; url.password = 'test'
    process.env.AUTH_DATABASE_URL = url.href
    process.env.PORT = '0'
    server = (await import('./server')).server
  })
  afterAll(() => server?.stop(true))
}
const it = test.skipIf(!owner)

it('a link shows the name and does not use up the code', async () => {
  await code(player, 'ABCD2345')
  for (let i = 0; i < 2; i++) expect(await (await call('/_auth/go?code=ABCD-2345')).text()).toContain('Steve')
  const answer = await post('/_auth/login?next=/stats', {code:'abcd-2345'})
  expect(answer.status).toBe(303)
  expect(answer.headers.get('location')).toBe('/stats')
  expect((await post('/_auth/login', {code:'ABCD2345'})).status).toBe(400)
})

it('an old, wrong or empty code does not work', async () => {
  await code(player, 'EXPIRED2', -1)
  for (const value of ['EXPIRED2', 'WRONG234', '']) {
    expect((await post('/_auth/login', {code:value})).status).toBe(400)
    expect((await call('/_auth/go?code=' + value)).status).toBe(400)
  }
})

it('pages learn who is logged in', async () => {
  const cookie = await login(player, 'PLAYER22')
  for (const need of ['player', 'nobody']) {
    const answer = await call('/check?need=' + need, {cookie})
    expect(answer.status).toBe(204)
    expect(answer.headers.get('x-erethon-player')).toBe(player)
    expect(answer.headers.get('x-erethon-name')).toBe('Steve')
  }
  expect(await (await call('/_auth/me', {cookie})).json()).toEqual({player:{id:player, name:'Steve', team:false}})
})

it('without a login', async () => {
  const known = await call('/check?need=nobody')
  expect(known.status).toBe(204)
  expect(known.headers.has('x-erethon-player')).toBe(false)
  const page = await call('/check?need=player', {headers:{'x-forwarded-uri':'/stats?a=1', accept:'text/html'}})
  expect(page.headers.get('location')).toBe('https://erethon.de/_auth/login?next=%2Fstats%3Fa%3D1')
  expect((await call('/check?need=player', {headers:{accept:'application/json'}})).status).toBe(401)
  expect((await call('/check?need=player', {cookie:'__Host-erethon=made-up'})).status).toBe(303)
  expect(await (await call('/_auth/me')).json()).toEqual({player:null})
})

it('the docs want a role and a login from today', async () => {
  const uri = {headers:{'x-forwarded-uri':'/docs/a'}}
  expect((await call('/check', uri)).status).toBe(303)
  const cookie = await login(player, 'NOROLE22')
  expect((await call('/check', {...uri, cookie})).status).toBe(303)
  expect((await call('/_auth/login?next=/docs/a', {cookie})).status).toBe(403)
  const team = await login(editor, 'EDITOR22')
  expect((await call('/check', {...uri, cookie:team})).status).toBe(204)
  expect((await (await call('/_auth/me', {cookie:team})).json()).player.team).toBe(true)
  await sql`update auth_site.sessions set created_at = now() - interval '13 hours' where player_id = ${editor}`
  expect((await call('/check', {...uri, cookie:team})).status).toBe(303)
  expect((await call('/check?need=player', {cookie:team})).status).toBe(204)
})

it('passwords are for the team', async () => {
  expect((await post('/_auth/login?next=/docs/', {name:'Alex', password:'team password'})).headers.get('location')).toBe('/docs/')
  expect((await post('/_auth/login', {name:'Alex', password:'wrong'})).status).toBe(401)
  expect((await post('/_auth/login', {name:'Steve', password:'team password'})).status).toBe(401)
})

it('logging out here and everywhere', async () => {
  const first = await login(player, 'LOGOUT22')
  await post('/_auth/logout', {}, {cookie:first})
  expect((await call('/check?need=player', {cookie:first})).status).toBe(303)
  const second = await login(player, 'LOGOUT33')
  await sql`update players set web_session_version = web_session_version + 1 where player_id = ${player}`
  expect((await call('/check?need=player', {cookie:second})).status).toBe(303)
})

it('other sites can neither log in nor be the destination', async () => {
  await code(player, 'FOREIGN2')
  expect((await post('/_auth/login', {code:'FOREIGN2'}, {headers:{origin:'https://evil.example'}})).status).toBe(403)
  for (const next of ['//evil.example', 'https://evil.example', '/\\evil.example', '/%0d', '/_auth/logout', '/.//evil.example', '/\t/evil.example']) {
    await code(player, 'FOREIGN2')
    const location = (await post('/_auth/login?next=' + encodeURIComponent(next), {code:'FOREIGN2'})).headers.get('location')!
    expect(new URL(location, 'https://erethon.de').origin).toBe('https://erethon.de')
  }
})

it('guessing is slow', async () => {
  let status = 0
  for (let i = 0; i < 21; i++) status = (await post('/_auth/login', {code:'GUESS' + i}, {headers:{'x-forwarded-for':'1.1.1.1, 9.9.9.9'}})).status
  expect(status).toBe(429)
})

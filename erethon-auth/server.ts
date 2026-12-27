import { SQL } from 'bun'
import { verifyHecatePassword } from '../hermes/web/password'

const db = new URL(process.env.AUTH_DATABASE_URL!)
const sql = new SQL({adapter:'postgres', hostname:db.hostname, port:Number(db.port),
  username:db.username, password:db.password, database:db.pathname.slice(1), max:5})
const hosts = (process.env.AUTH_HOSTS || 'erethon.de,erethon.net').split(',')
const cookie = '__Host-erethon'
const sessionDays = 30
// Pages for the team want a login from today.
const internal = ['/docs', '/argus', '/wiki', '/spieler', '/fraktionen', '/allianzen']
const docsMillis = 12 * 3600 * 1000

type Session = {id:string, name:string, docs:boolean, created:Date}

const attempts = new Map<string, number>()
setInterval(() => attempts.clear(), 60_000)
setInterval(() => sql`delete from auth_site.sessions where expires_at < now()`.catch(() => {}), 3600_000)

function limited(key:string, limit:number) {
  const n = (attempts.get(key) || 0) + 1
  attempts.set(key, n)
  return n > limit
}

const hash = (value:string) => new Bun.CryptoHasher('sha256').update(value).digest('hex')
const escape = (value:string) => Bun.escapeHTML(value)

function readToken(req:Request) {
  return req.headers.get('cookie')?.split(/;\s*/).find(c => c.startsWith(cookie + '='))?.slice(cookie.length + 1) || ''
}

async function readSession(req:Request): Promise<Session | null> {
  const token = readToken(req)
  if (!token) return null
  // A higher version means that the player logged out everywhere.
  const [row] = await sql`select p.player_id, p.name, p.docs, s.created_at from auth_site.sessions s
    join auth_site.players p on p.player_id = s.player_id and p.version = s.version
    where s.token_hash = ${hash(token)} and s.expires_at > now()`
  return row ? {id:row.player_id, name:row.name || '', docs:row.docs, created:row.created_at} : null
}

const isFresh = (session:Session) => session.created.getTime() > Date.now() - docsMillis
const isInternal = (path:string) => internal.some(page => path === page || path.startsWith(page + '/'))

/** Only pages of this site, everything else could lead anywhere. */
function destination(value:string|null) {
  if (!value || !/^\/(?![\/\\])[^\\\x00-\x20]*$/.test(value)) return '/'
  const url = new URL(value, 'https://erethon.de')
  return url.origin === 'https://erethon.de' && !url.pathname.startsWith('/_auth') && !url.pathname.startsWith('//') ? value : '/'
}

const headers = {
  'Cache-Control':'private, no-store',
  'Content-Type':'text/html; charset=utf-8',
  'Content-Security-Policy':"default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'",
  'Referrer-Policy':'same-origin',
  'X-Content-Type-Options':'nosniff',
  'X-Robots-Tag':'noindex'
}

const texts = {
  en: {
    title:'Log in', how:'Join the Minecraft server and type <code>/web</code>. Click the link in the chat, or enter the code here.',
    code:'Code', login:'Log in', first:'No sign-up needed: your Minecraft account is your Erethon account.',
    team:'Log in with a password (team)', name:'Minecraft name', password:'Web password',
    as:(name:string) => `Log in as ${name}?`, warning:'Only continue if you typed <code>/web</code> yourself.',
    here:(name:string) => `You are logged in as ${name}`, go:'Continue', logout:'Log out',
    badCode:'This code is wrong or no longer valid. Type /web again to get a new one.',
    badPassword:'Wrong name or password, or this account is not on the team.',
    wait:'Too many attempts. Please try again in a minute.', docs:'Your account has no access to this page. It is only for the team.'
  },
  de: {
    title:'Anmelden', how:'Geh auf den Minecraft-Server und gib <code>/web</code> ein. Klick auf den Link im Chat oder gib den Code hier ein.',
    code:'Code', login:'Anmelden', first:'Du musst dich nicht registrieren: Dein Minecraft-Account ist dein Erethon-Account.',
    team:'Mit Passwort anmelden (Team)', name:'Minecraft-Name', password:'Web-Passwort',
    as:(name:string) => `Als ${name} anmelden?`, warning:'Mach nur weiter, wenn du <code>/web</code> selbst eingegeben hast.',
    here:(name:string) => `Du bist als ${name} angemeldet`, go:'Weiter', logout:'Abmelden',
    badCode:'Dieser Code ist falsch oder nicht mehr gültig. Gib noch einmal /web ein, um einen neuen zu bekommen.',
    badPassword:'Name oder Passwort ist falsch, oder dieser Account gehört nicht zum Team.',
    wait:'Zu viele Versuche. Bitte versuch es in einer Minute noch einmal.', docs:'Dein Account hat keinen Zugriff auf diese Seite. Sie ist nur für das Team.'
  }
}
type Texts = typeof texts.en

function language(req:Request): 'en'|'de' {
  return /^\s*de\b/i.test(req.headers.get('accept-language') || '') ? 'de' : 'en'
}

function page(req:Request, title:string, body:string, status=200) {
  return new Response(`<!doctype html><html lang="${language(req)}"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>Erethon · ${title}</title>
<style>*{box-sizing:border-box}body{margin:0;display:grid;place-items:center;min-height:100svh;background:#101921;color:#f3f6fa;font:1rem/1.55 system-ui}
main{width:min(92%,26rem);padding:2rem;background:#1a2934;border:1px solid #405463;border-radius:1rem}
strong{letter-spacing:.18em;color:#89e4cc}h1{font-size:1.75rem;line-height:1.2;margin:.5rem 0;overflow-wrap:anywhere}label{display:block;margin-top:1rem}
code{padding:.1rem .4rem;background:#101921;border-radius:.3rem;color:#89e4cc}
input,button,.button{display:block;width:100%;padding:.75rem;font:inherit;border-radius:.4rem;border:1px solid #859faf;background:#101921;color:inherit}
.code{font-size:1.5rem;letter-spacing:.15em;text-align:center;text-transform:uppercase}
button,.button{margin-top:1.5rem;background:#89e4cc;color:#102430;font-weight:bold;text-align:center;text-decoration:none;cursor:pointer}
.quiet{background:none;color:inherit;font-weight:normal;margin-top:.75rem}small,summary{color:#b4c3cd}summary{cursor:pointer;margin-top:1.5rem}
:focus-visible{outline:3px solid #ffda85;outline-offset:3px}[role=alert]{color:#ffb8ae}</style>
<main><strong>ERETHON</strong><h1>${title}</h1>${body}</main></html>`, {headers, status})
}

const alert = (error:string) => error ? `<p role="alert">${error}</p>` : ''

function loginPage(req:Request, t:Texts, next:string, error='', status=200) {
  const action = `/_auth/login?next=${encodeURIComponent(next)}`
  return page(req, t.title, `${alert(error)}<p>${t.how}</p>
<form method="post" action="${escape(action)}"><label>${t.code}<input class="code" required name="code" maxlength="12" autocomplete="one-time-code" autocapitalize="characters" spellcheck="false" autofocus></label>
<button>${t.login}</button></form><p><small>${t.first}</small></p>
<details><summary>${t.team}</summary><form method="post" action="${escape(action)}">
<label>${t.name}<input required name="name" autocomplete="username" maxlength="16"></label>
<label>${t.password}<input required type="password" name="password" autocomplete="current-password"></label>
<button>${t.login}</button></form></details>`, status)
}

function accountPage(req:Request, t:Texts, session:Session, next:string, error='', status=200) {
  return page(req, t.here(escape(session.name)), `${alert(error)}${error ? '' : `<a class="button" href="${escape(next)}">${t.go}</a>`}
<form method="post" action="/_auth/logout"><button class="quiet">${t.logout}</button></form>`, status)
}

function redirect(location:string, token?:string) {
  const h = new Headers(headers)
  h.set('Location', location)
  if (token !== undefined) h.set('Set-Cookie', `${cookie}=${token}; Path=/; Secure; HttpOnly; SameSite=Lax; Max-Age=${token ? sessionDays * 86400 : 0}`)
  return new Response(null, {status:303, headers:h})
}

async function start(req:Request, id:string, version:number, next:string) {
  const old = readToken(req)
  if (old) await sql`delete from auth_site.sessions where token_hash = ${hash(old)}`
  const token = Buffer.from(crypto.getRandomValues(new Uint8Array(32))).toString('base64url')
  await sql`insert into auth_site.sessions (token_hash, player_id, version, expires_at)
    values (${hash(token)}, ${id}, ${version}, now() + ${sessionDays} * interval '1 day')`
  return redirect(next, token)
}

const cleanCode = (value:unknown) => String(value || '').toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 12)

/** Traefik asks before it passes a request on. The answer carries who it is. */
async function check(req:Request, need:string) {
  let session: Session | null
  try {
    session = await readSession(req)
  } catch (e) {
    // Public pages stay up without the database, they just do not know anybody.
    if (need === 'nobody') return new Response(null, {status:204})
    throw e
  }
  if (session ? need !== 'docs' || session.docs && isFresh(session) : need === 'nobody') {
    return new Response(null, {status:204, headers:session ? {'X-Erethon-Player':session.id, 'X-Erethon-Name':session.name} : {}})
  }
  const accept = req.headers.get('accept')
  if (accept && !accept.includes('text/html')) return new Response(null, {status:401})
  const host = req.headers.get('x-forwarded-host') || ''
  if (!hosts.includes(host)) return new Response(null, {status:403})
  return redirect(`https://${host}/_auth/login?next=${encodeURIComponent(destination(req.headers.get('x-forwarded-uri')))}`)
}

export const server = Bun.serve({
  port:Number(process.env.PORT || 3000), maxRequestBodySize:8192,
  error() { return new Response('Authentication unavailable', {status:503, headers}) },
  async fetch(req) {
    const url = new URL(req.url)
    if (url.pathname === '/ready') {
      await sql`select player_id from auth_site.players limit 0`
      return new Response('ready')
    }
    if (url.pathname === '/check') {
      const need = url.searchParams.get('need')
      return check(req, need === 'player' || need === 'nobody' ? need : 'docs')
    }
    const t: Texts = texts[language(req)]
    const next = destination(url.searchParams.get('next'))

    if (req.method === 'GET') {
      if (url.pathname === '/_auth/me') {
        const session = await readSession(req)
        return Response.json({player:session ? {id:session.id, name:session.name, team:session.docs} : null}, {headers:{'Cache-Control':'private, no-store'}})
      }
      if (url.pathname === '/_auth/go') {
        // Only shows whose code it is. Chat programs and browsers open links in advance, which must not use it up.
        const code = cleanCode(url.searchParams.get('code'))
        if (limited('code:' + address(req), 20)) return loginPage(req, t, '/', t.wait, 429)
        const [row] = await sql`select p.name from public.web_logins l join auth_site.players p on p.player_id = l.player_id
          where l.code_hash = ${hash(code)} and l.expires_at > now()`
        if (!row) return loginPage(req, t, next, t.badCode, 400)
        return page(req, t.as(escape(row.name || '')), `<p>${t.warning}</p><form method="post" action="${escape('/_auth/login?next=' + encodeURIComponent(next))}">
<input type="hidden" name="code" value="${code}"><button>${t.login}</button></form>`)
      }
      if (url.pathname === '/_auth/login' || url.pathname === '/_auth/logout') {
        const session = await readSession(req)
        if (!session) return loginPage(req, t, next)
        if (isInternal(next) && !session.docs) return accountPage(req, t, session, next, t.docs, 403)
        if (isInternal(next) && !isFresh(session)) return loginPage(req, t, next)
        return accountPage(req, t, session, next)
      }
      return new Response(null, {status:404})
    }

    if (req.method !== 'POST') return new Response(null, {status:405})
    if (!hosts.includes(url.host) || req.headers.get('origin') !== 'https://' + url.host) return new Response(null, {status:403})
    if (url.pathname === '/_auth/logout') {
      await sql`delete from auth_site.sessions where token_hash = ${hash(readToken(req))}`
      return redirect('/', '')
    }
    if (url.pathname !== '/_auth/login') return new Response(null, {status:404})
    const data = await req.formData()
    if (data.has('code')) {
      if (limited('code:' + address(req), 20)) return loginPage(req, t, next, t.wait, 429)
      const [used] = await sql`delete from public.web_logins where code_hash = ${hash(cleanCode(data.get('code')))} and expires_at > now() returning player_id`
      const [player] = used ? await sql`select player_id, version from auth_site.players where player_id = ${used.player_id}` : []
      return player ? start(req, player.player_id, player.version, next) : loginPage(req, t, next, t.badCode, 400)
    }
    const name = String(data.get('name') || '').trim().toLowerCase()
    const password = String(data.get('password') || '')
    if (limited('global', 80) || limited('user:' + name, 8)) return loginPage(req, t, next, t.wait, 429)
    const [row] = await sql`select * from auth_docs.accounts where lower(last_known_name) = ${name}`
    const dummy = 'pbkdf2_sha256$210000$AAAAAAAAAAAAAAAAAAAAAA==$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA='
    const valid = await verifyHecatePassword(password, row?.web_password_hash || dummy)
    if (!row || !valid || !password) return loginPage(req, t, next, t.badPassword, 401)
    return start(req, row.player_id, row.version, next)
  }
})

/** Traefik adds its own finding to whatever the visitor claimed. */
function address(req:Request) {
  return req.headers.get('x-forwarded-for')?.split(',').at(-1)?.trim() || 'unknown'
}

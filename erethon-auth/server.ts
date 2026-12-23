import { SQL } from 'bun'
import { verifyHecatePassword } from '../hermes/web/password'

const db = new URL(process.env.AUTH_DATABASE_URL!)
const sql = new SQL({adapter:'postgres', hostname:db.hostname, port:Number(db.port),
  username:db.username, password:db.password, database:db.pathname.slice(1), max:5})
const cookie = '__Host-erethon-docs'
const ttl = 12 * 3600
const sessions = new Map<string, {id:string, version:number, expires:number}>()
const attempts = new Map<string, number>()
setInterval(() => {
  for (const [key, s] of sessions) if (s.expires <= Date.now()) sessions.delete(key)
  attempts.clear()
}, 60000)

const headers = {
  'Cache-Control':'private, no-store',
  'Content-Type':'text/html; charset=utf-8',
  'Content-Security-Policy':"default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'",
  'Referrer-Policy':'same-origin'
}
function page(logout=false, error='', status=200, setup='', next='/docs/') {
  return new Response(`<!doctype html><html lang="en"><meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1"><title>Erethon · Internal docs</title>
  <style>*{box-sizing:border-box}body{margin:0;display:grid;place-items:center;min-height:100svh;background:#101921;color:#f3f6fa;font:1rem/1.55 system-ui}
  main{width:min(92%,26rem);padding:2rem;background:#1a2934;border:1px solid #405463;border-radius:1rem}
  a{color:#89e4cc}strong{letter-spacing:.18em;color:#89e4cc}h1{font-size:1.75rem;margin:.5rem 0}label{display:block;margin-top:1rem}
  input,button{width:100%;padding:.75rem;font:inherit;border-radius:.4rem;border:1px solid #859faf;background:#101921;color:inherit}
  button{margin-top:1.5rem;background:#89e4cc;color:#102430;font-weight:bold;cursor:pointer}
  :focus-visible{outline:3px solid #ffda85;outline-offset:3px}[role=alert]{color:#ffb8ae}</style>
  <main><strong>ERETHON</strong><h1>Internal docs</h1>
  ${error ? '<p role="alert">'+error+'</p>' : ''}
  <form method="post">${logout ? '' : setup==='finish' ? `
  <p>Run <code>/web confirm</code> on the dev server for your own request, then set your password here.</p>
  <input type="hidden" name="finish" value="yes">
  <label>New web password<input required type="password" minlength="12" name="password" autocomplete="new-password"></label>
  <label>Repeat password<input required type="password" name="repeat" autocomplete="new-password"></label>` : `
  ${setup ? 'Join the Minecraft dev server first. Setup requires in-game confirmation. Docs access requires a separate role.' : 'Sign in with your Hermes account.'}
  <label>Minecraft name<input required name="name" autocomplete="username" maxlength="16"></label>
  ${setup ? '' : '<label>Web password<input required type="password" name="password" autocomplete="current-password"></label>'}`}
  <button>${logout?'Sign out':setup==='finish'?'Save password':setup?'Start setup':'Sign in'}</button></form>
  ${logout?'':`<p><a href="/_auth/${setup?'login':'setup'}?next=${encodeURIComponent(next)}">${setup?'Back to sign in':'Set up a web account'}</a></p>`}
  </main></html>`, {headers,status})
}

function redirect(location:string, token?:string) {
  const h = new Headers(headers)
  h.set('Location',location)
  if (token !== undefined) h.set('Set-Cookie',`${cookie}=${token}; Path=/; Secure; HttpOnly; SameSite=Lax; Max-Age=${token?ttl:0}`)
  return new Response(null,{status:303,headers:h})
}
function destination(value:string|null) {
  return value?.startsWith('/docs/') && !/[\\\r\n]/.test(value) && new URL(value,'https://erethon.de').pathname.startsWith('/docs/') ? value : '/docs/'
}
function limited(key:string, limit:number) {
  const n = (attempts.get(key) || 0)+1
  attempts.set(key,n)
  return n>limit
}

const setupCookie = '__Host-erethon-setup'
async function setupAccount(req:Request, data:FormData, name:string, password:string, next:string) {
  const finish = data.get('finish')==='yes'
  const stage = finish?'finish':'start'
  const fail = (message:string,status=400)=>page(false,message,status,stage,next)
  const token = req.headers.get('cookie')?.split(/;\s*/).find(c=>c.startsWith(setupCookie+'='))?.slice(setupCookie.length+1)
  if (finish && !token) return page(false,'Setup expired. Start again.',400,'start',next)
  if (finish && (password.length<12 || password!==data.get('repeat'))) return fail('Enter matching passwords of at least 12 characters.')
  if (!finish && !/^[a-z0-9_]{1,16}$/.test(name)) return fail('Enter your Minecraft name.')
  const ip = req.headers.get('x-forwarded-for')?.split(',')[0].trim()
  if (!ip || limited('setup:'+ip,10) || (!finish && limited('setup-name:'+name,3))) return fail('Try again in a minute.',429)
  try {
    const response = await fetch('http://mc.mc-dev.svc.cluster.local:8081/api/auth/setup/'+stage,{
      method:'POST',redirect:'error',signal:AbortSignal.timeout(6000),
      headers:{'Content-Type':'application/json','X-Forwarded-For':ip},
      body:JSON.stringify(finish?{token:decodeURIComponent(token!),password}:{playerName:name})
    })
    const result = await response.json()
    if (!response.ok || !result.success) return fail(finish?'Confirm in game first. If setup expired, start again.':'Check your name and join the dev server first.')
    if (!finish && !result.token) throw Error()
    const out = finish ? page(false,'Password saved. Sign in if you have a docs role.',200,'',next) : page(false,'',200,'finish',next)
    if (finish) out.headers.set('Location','/_auth/login?created=1&next='+encodeURIComponent(next))
    out.headers.set('Set-Cookie',setupCookie+'='+(finish?'':encodeURIComponent(result.token))+'; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age='+(finish?0:600))
    return finish ? new Response(null,{status:303,headers:out.headers}) : out
  } catch { return fail('Account setup is unavailable. The dev server must be online.',503) }
}

Bun.serve({
  port:3000, maxRequestBodySize:8192,
  error(){ return new Response('Authentication unavailable',{status:503,headers}) },
  async fetch(req) {
    const url = new URL(req.url)
    if (url.pathname==='/ready') {
      await sql`select player_id from auth_docs.accounts limit 0`
      return new Response('ready')
    }
    const token = req.headers.get('cookie')?.split(/;\s*/).find(c=>c.startsWith(cookie+'='))?.slice(cookie.length+1) || ''
    if (url.pathname==='/check') {
      const session = sessions.get(token)
      if (session && session.expires>Date.now()) {
        const [row] = await sql`select version from auth_docs.accounts where player_id=${session.id}`
        if (row && row.version===session.version) return new Response(null,{status:204})
        sessions.delete(token)
      }
      const path = destination(req.headers.get('x-forwarded-uri'))
      const host = req.headers.get('x-forwarded-host')
      if (host !== 'erethon.de' && host !== 'erethon.net') return new Response(null,{status:403})
      return redirect('https://'+host+'/_auth/login?next='+encodeURIComponent(path))
    }
    const logout = url.pathname==='/_auth/logout'
    const setup = url.pathname==='/_auth/setup'
    const next = destination(url.searchParams.get('next'))
    if (!logout && !setup && url.pathname!=='/_auth/login') return new Response(null,{status:404})
    if (req.method==='GET') return page(logout,url.searchParams.has('created')?'Password saved. You still need a docs role.':'',200,setup?'start':'',next)
    if (req.method!=='POST' || !['https://erethon.de','https://erethon.net'].includes('https://'+url.host)
        || req.headers.get('origin')!=='https://'+url.host) return new Response(null,{status:403})
    if (logout) {
      sessions.delete(token)
      return redirect('/_auth/login','')
    }
    const data = await req.formData()
    const name = String(data.get('name')||'').trim().toLowerCase()
    const password = String(data.get('password')||'')
    if (setup) return setupAccount(req,data,name,password,next)
    if (limited('global',80) || limited('user:'+name,8)) return page(false,'Please try again in a minute.',429)
    const [row] = await sql`select * from auth_docs.accounts where lower(last_known_name)=${name}`
    const dummy = 'pbkdf2_sha256$210000$AAAAAAAAAAAAAAAAAAAAAA==$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA='
    const valid = await verifyHecatePassword(password,row?.web_password_hash || dummy)
    if (!row || !valid || !password) return page(false,'Sign-in failed. Check your credentials and docs access.',401)
    const key = crypto.randomUUID()+crypto.randomUUID()
    sessions.delete(token)
    sessions.set(key,{id:row.player_id,version:row.version,expires:Date.now()+ttl*1000})
    return redirect(destination(url.searchParams.get('next')),key)
  }
})

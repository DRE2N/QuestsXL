# Erethon Auth API

How another page or service on erethon.de and erethon.net finds out which player it is talking to. How the login itself is run and deployed is in [README.md](README.md).

Players log in with a code from `/web` in the game. You never see passwords, codes or sessions. You get the player's UUID and name.

| You have | Use |
|---|---|
| A page or API with its own server | [Middleware](#pages-with-a-server) and two request headers |
| Static files only | [`GET /_auth/me`](#get-_authme) from JavaScript |
| A button to log in or out | [Links and forms](#log-in-and-out) |

## Pages with a server

Traefik asks the login service about every request before it reaches you. Add one middleware to the ingress of your page:

| Middleware | Who gets through | Without a login |
|---|---|---|
| `erethon-player-required@kubernetescrd` | Logged in players | Browsers go to the login and come back afterwards. Requests whose `Accept` has no `text/html`, like `fetch`, get status 401 |
| `erethon-player-known@kubernetescrd` | Everybody | You get the request without the two headers |

```yaml
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: stats
  namespace: erethon
  annotations:
    cert-manager.io/cluster-issuer: letsencrypt-production
    traefik.ingress.kubernetes.io/router.entrypoints: websecure
    traefik.ingress.kubernetes.io/router.middlewares: erethon-player-known@kubernetescrd
```

Several middlewares are separated by commas and run in that order.

### Request headers

| Header | Example | |
|---|---|---|
| `X-Erethon-Player` | `069a79f4-44e9-4726-a5be-fca90e38aaf5` | UUID of the Minecraft account. It never changes, so store this one |
| `X-Erethon-Name` | `Notch` | Last known name, only to show it. Players can change it |

Both are there or neither is. Traefik removes them if a visitor sends them, so they can be trusted **as long as every way to your service goes through one of the middlewares**. Do not give it a public port or a second ingress without them.

```ts
Bun.serve({
  port: 3000,
  fetch(req) {
    const player = req.headers.get('X-Erethon-Player')
    if (!player) return new Response('Not logged in', { status: 401 })
    return Response.json({ player, name: req.headers.get('X-Erethon-Name') })
  }
})
```

### What you still have to do

- **Decide what a player may see.** The login only says who it is, not what they are allowed to do. Roles are not passed on.
- **Check where changes come from.** Before anything that changes data, compare the `Origin` header with your own host. Otherwise other sites can send requests in the player's name.
- **Do not cache personal answers.** Send `Cache-Control: private, no-store`.
- **Do not log the `Cookie` header.** It contains the player's login.

## Endpoints

They exist on both hosts. Logins are separate per host: whoever is logged in on erethon.de is not logged in on erethon.net.

### GET /_auth/me

Who is logged in. Always status 200 if the service works.

```json
{"player": {"id": "069a79f4-44e9-4726-a5be-fca90e38aaf5", "name": "Notch", "team": false}}
```

```json
{"player": null}
```

```js
const { player } = await fetch('/_auth/me').then(answer => answer.json())
```

`team` says whether the player can open the pages for the team, like `/docs`. They may still have to log in again if the login is older than 12 hours.

It only works from pages on the same host. Use it to show a name or a button, not to protect anything: visitors control what runs in their browser.

### Log in and out

```html
<a href="/_auth/login?next=/stats">Log in</a>

<form method="post" action="/_auth/logout"><button>Log out</button></form>
```

`next` is where the player lands afterwards. It has to be a path on the same host. Anything else, and paths below `/_auth`, lead to `/`. Encode it if it contains `?` or `&`.

Logging out has to be a POST from a page on the same host. It ends the login in this browser and leads to `/`.

### All endpoints

| Request | Answer |
|---|---|
| `GET /_auth/login?next=` | Login page, or who is logged in |
| `POST /_auth/login?next=` | Form with `code`, or `name` and `password` for the team. 303 to `next`, 400 wrong or old code, 401 wrong password, 429 too many attempts |
| `GET /_auth/go?code=&next=` | The link from the game. Asks before it logs in |
| `POST /_auth/logout` | 303 to `/` |
| `GET /_auth/me` | JSON, see above |

A POST needs an `Origin` header with the same host, which browsers send by themselves. Otherwise the answer is 403.

`GET /check?need=player`, `need=nobody` and `need=docs` are for the middlewares and not reachable from outside.

## How long a login lasts

30 days, also over restarts. It ends earlier when the player logs out, types `/web logout` in the game (all devices), logs out of Hermes, or sets a new web password.

## When something is down

| Down | `player-required` | `player-known` | `/_auth/me` |
|---|---|---|---|
| Minecraft server | Works. New logins only with a team password | Works | Works |
| Database | Status 503 | Works, nobody is known | Status 503 |
| Login service | Error from Traefik | Error from Traefik | Error from Traefik |

## Developing locally

There is no login service on your computer. Send the headers yourself:

```
curl -H "X-Erethon-Player: 069a79f4-44e9-4726-a5be-fca90e38aaf5" -H "X-Erethon-Name: Notch" http://localhost:3000/
```

Never build a fallback player into the service itself.

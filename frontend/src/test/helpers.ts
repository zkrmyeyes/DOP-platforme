import { vi } from 'vitest'

/** Jeton au format JWT (signature factice : le front ne la vérifie pas). */
export function fakeJwt(payload: Record<string, unknown>): string {
  // JSON encodé en UTF-8 puis en base64url, comme auth-service
  const encode = (value: unknown) =>
    btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(value))))
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '')
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.signature`
}

export function accessToken(role: string, email = 'agent@test.ma', extra: Record<string, unknown> = {}): string {
  return fakeJwt({ sub: email, role, iss: 'dop-auth-service', exp: Math.floor(Date.now() / 1000) + 900, ...extra })
}

type Reponse = { status: number; body?: unknown }

/** Remplace fetch : chaque appel reçoit la réponse prévue pour son chemin (dans l'ordre, pour un même chemin). */
export function mockApi(routes: Record<string, Reponse[]>) {
  const appels: { path: string; body: unknown }[] = []
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const path = String(input).replace(/^\/api/, '')
    appels.push({ path, body: init?.body ? JSON.parse(String(init.body)) : undefined })
    const file = routes[path]
    const reponse = file?.shift()
    if (!reponse) throw new Error(`Appel inattendu : ${path}`)
    return new Response(reponse.body === undefined ? null : JSON.stringify(reponse.body), {
      status: reponse.status,
      headers: { 'Content-Type': 'application/json' },
    })
  })
  vi.stubGlobal('fetch', fetchMock)
  return appels
}

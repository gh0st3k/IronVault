// For tests only: a well-formed JWT with the given claims and a dummy signature. The web app never checks
// the signature (the API does that on every request), so a test only needs the token to have the right shape
export function fakeJwt(claims: Record<string, unknown>): string {
  return `${base64Url({ alg: 'HS256' })}.${base64Url(claims)}.signature`;
}

function base64Url(part: object): string {
  return btoa(JSON.stringify(part)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

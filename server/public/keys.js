// The secret of a link stands behind the "#", which a browser never sends anywhere. Two things are made of it:
// what the doorbell may know (who is calling), and what it may not (the key for sound and picture, a new one for each call).
// The tablet makes the same two in the same way.
const bytes = s => new TextEncoder().encode(s)
const url64 = b => btoa(String.fromCharCode(...new Uint8Array(b))).replace(/=+$/, '').replaceAll('+', '-').replaceAll('/', '_')

async function derive(secret, purpose) {
  const key = await crypto.subtle.importKey('raw', bytes(secret), 'HKDF', false, ['deriveBits'])
  return url64(await crypto.subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(32), info: bytes(purpose) }, key, 256))
}

export const authOf = secret => derive(secret, 'bell')
export const callKey = (secret, call) => derive(secret, 'call ' + call)
export const hashOf = async auth => [...new Uint8Array(await crypto.subtle.digest('SHA-256', bytes(auth)))].map(b => b.toString(16).padStart(2, '0')).join('')
export const newSecret = () => url64(crypto.getRandomValues(new Uint8Array(24)))

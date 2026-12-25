const ROLES = ['NONE', 'VIEWER', 'AUTHOR', 'EDITOR', 'ADMIN'];

export function hasRole(actual: string, required: 'VIEWER' | 'EDITOR' | 'ADMIN') {
  return ROLES.indexOf(actual) >= ROLES.indexOf(required);
}

/** Every player can have a web account, so one without a role must not get in. */
export function normalizeWebRole(value: unknown) {
  const role = String(value || '').trim().toUpperCase();
  return ROLES.includes(role) ? role : 'NONE';
}

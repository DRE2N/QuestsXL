import { expect, test } from 'bun:test';
import { hasRole, normalizeWebRole } from '../roles';

test('accounts without a known role do not get in', () => {
  for (const value of [null, undefined, '', ' ', 'PLAYER', 'NONE']) {
    expect(normalizeWebRole(value)).toBe('NONE');
    expect(hasRole(normalizeWebRole(value), 'VIEWER')).toBe(false);
  }
});

test('roles include the ones below', () => {
  expect(normalizeWebRole(' admin ')).toBe('ADMIN');
  expect(hasRole('AUTHOR', 'VIEWER')).toBe(true);
  expect(hasRole('AUTHOR', 'EDITOR')).toBe(false);
  expect(hasRole('EDITOR', 'EDITOR')).toBe(true);
  expect(hasRole('EDITOR', 'ADMIN')).toBe(false);
});

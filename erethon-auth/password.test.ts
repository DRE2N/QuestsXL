import { test, expect } from 'bun:test'
import { pbkdf2Sync } from 'node:crypto'
import { verifyHecatePassword } from '../hermes/web/password'

test('Hecate PBKDF2 format and wrong password', async () => {
  const salt = Buffer.alloc(16, 5)
  const hash = pbkdf2Sync('sample', salt, 210000, 32, 'sha256')
  const stored = ['pbkdf2_sha256',210000,salt.toString('base64'),hash.toString('base64')].join('$')
  expect(await verifyHecatePassword('sample', stored)).toBe(true)
  expect(await verifyHecatePassword('wrong', stored)).toBe(false)
  expect(await verifyHecatePassword('sample', stored.slice(0,-10))).toBe(false)
})

import type { WebUser } from '../api/types';

export const ROLES: Array<{ value: WebUser['role']; label: string }> = [
  { value: 'NONE', label: 'No access' },
  { value: 'VIEWER', label: 'Viewer' },
  { value: 'AUTHOR', label: 'Author' },
  { value: 'EDITOR', label: 'Editor' },
  { value: 'ADMIN', label: 'Admin' }
];
const LIMIT = 12;
const rank = (user: WebUser) => ROLES.findIndex(({ value }) => value === user.role);

/** Without a search the team by name, otherwise everybody it fits, names that start with it first. */
export function usersToShow(users: WebUser[], team: ReadonlySet<string>, search: string) {
  const text = search.trim().toLowerCase();
  const byName = (left: WebUser, right: WebUser) => left.playerName.localeCompare(right.playerName, undefined, { sensitivity: 'base' });
  if (!text) return { shown: users.filter(({ playerId }) => team.has(playerId)).sort(byName), hidden: 0 };
  const starts = (user: WebUser) => Number(user.playerName.toLowerCase().startsWith(text));
  const found = users.filter(({ playerName, playerId }) => playerName.toLowerCase().includes(text) || playerId === text)
    .sort((left, right) => starts(right) - starts(left) || rank(right) - rank(left) || byName(left, right));
  return { shown: found.slice(0, LIMIT), hidden: Math.max(0, found.length - LIMIT) };
}

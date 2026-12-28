import { useEffect, useState } from 'react';
import { Badge, Loader, Modal, Select, Text, TextInput } from '@mantine/core';
import { IconSearch } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { WebUser } from '../../api/types';
import { ROLES, usersToShow } from '../../model/users';

/** Shows the team. Everybody else who has a web account is found by name, as there can be hundreds of them. */
export function UsersModal({ opened, onClose, ownId }: { opened: boolean; onClose: () => void; ownId: string }) {
  const [users, setUsers] = useState<WebUser[]>();
  // Whoever loses the role stays in the list until it is opened again, so a wrong click can be undone.
  const [team, setTeam] = useState<ReadonlySet<string>>(new Set());
  const [search, setSearch] = useState('');
  const [saving, setSaving] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!opened) return;
    let closed = false;
    setSearch('');
    setError('');
    api<WebUser[]>('/api/users').then((loaded) => {
      if (closed) return;
      setUsers(loaded);
      setTeam(new Set(loaded.filter(({ role }) => role !== 'NONE').map(({ playerId }) => playerId)));
    }).catch((problem) => { if (!closed) setError(problem instanceof Error ? problem.message : String(problem)); });
    return () => { closed = true; };
  }, [opened]);

  const setRole = async (user: WebUser, role: WebUser['role']) => {
    setSaving(user.playerId);
    setError('');
    try {
      const saved = await api<WebUser>('/api/users/role', { method: 'POST', body: JSON.stringify({ playerId: user.playerId, role }) });
      setUsers((current) => current?.map((other) => other.playerId === saved.playerId ? { ...other, role: saved.role } : other));
      setTeam((current) => new Set(current).add(saved.playerId));
    } catch (problem) {
      setError(problem instanceof Error ? problem.message : String(problem));
    } finally {
      setSaving('');
    }
  };

  const { shown, hidden } = usersToShow(users ?? [], team, search);
  return <Modal opened={opened} onClose={onClose} title="User roles" size="lg">
    <TextInput data-autofocus aria-label="Search players" placeholder="Search all players by name" leftSection={<IconSearch size={16} />} value={search} onChange={(event) => setSearch(event.currentTarget.value)} />
    {error && <Text c="red" size="sm" mt="sm" role="alert">{error}</Text>}
    {!users ? !error && <Loader size="sm" my="lg" /> : <div className="userList">
      <h3>{search.trim() ? 'Players' : 'Team'}</h3>
      {shown.map((user) => <div key={user.playerId} className="userRow">
        <span title={user.playerId}>{user.playerName || user.playerId}</span>
        {user.playerId === ownId && <Badge size="sm" variant="light">You</Badge>}
        <Select aria-label={`Role of ${user.playerName || user.playerId}`} w={150} ml="auto" flex="0 0 auto" allowDeselect={false} data={ROLES} value={user.role}
          disabled={user.playerId === ownId || saving !== ''} onChange={(role) => role && role !== user.role && void setRole(user, role as WebUser['role'])} />
      </div>)}
      {shown.length === 0 && <p>{search.trim() ? 'Nobody found. Players show up here after they typed /web in the game.' : 'Nobody has a role yet.'}</p>}
      {hidden > 0 && <p>{hidden} more, type more of the name</p>}
    </div>}
  </Modal>;
}

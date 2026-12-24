import { useEffect } from 'react';
import { Box, Button, Group, Modal, Paper, Select, Stack, Text } from '@mantine/core';
import { IconReload } from '@tabler/icons-react';
import type { WebUser } from '../../api/types';

export function UsersModal({ opened, onClose, users, onRefresh, onSetRole }: {
  opened: boolean;
  onClose: () => void;
  users: WebUser[];
  onRefresh: () => Promise<void>;
  onSetRole: (playerId: string, role: WebUser['role']) => Promise<void>;
}) {
  useEffect(() => {
    if (opened) void onRefresh();
  }, [opened]);

  return (
    <Modal opened={opened} onClose={onClose} title="User roles" size="lg">
      <Stack>
        <Group justify="space-between">
          <Text size="sm" c="dimmed">Assign Hermes web roles for registered players.</Text>
          <Button size="xs" variant="light" leftSection={<IconReload size={16} />} onClick={() => void onRefresh()}>Refresh users</Button>
        </Group>
        <Stack gap="xs" mah={520} style={{ overflow: 'auto' }}>
          {users.map((user) => (
            <Paper key={user.playerId} p="sm" withBorder>
              <Group justify="space-between">
                <Box>
                  <Text fw={600}>{user.playerName || user.playerId}</Text>
                  <Text size="xs" c="dimmed">{user.playerId}</Text>
                </Box>
                <Select w={140} value={user.role} data={['NONE', 'VIEWER', 'AUTHOR', 'EDITOR', 'ADMIN']} onChange={(role) => role && void onSetRole(user.playerId, role as WebUser['role'])} />
              </Group>
            </Paper>
          ))}
          {users.length === 0 && <Text c="dimmed" ta="center" py="xl">No registered web users found.</Text>}
        </Stack>
      </Stack>
    </Modal>
  );
}

import { useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { Box, Button, Code, Divider, Group, MantineProvider, Paper, PasswordInput, Stack, Tabs, Text, TextInput, Title } from '@mantine/core';
import { api } from '../../api/client';
import { theme } from '../../theme';

type AuthResult = { success: boolean; message: string; token?: string };

export function LoginScreen({ onLogin, error, serverPanel }: { onLogin: () => void; error: string; serverPanel?: ReactNode }) {
  const [playerName, setPlayerName] = useState('');
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [setupToken, setSetupToken] = useState('');
  const [setupMessage, setSetupMessage] = useState('');
  const [localError, setLocalError] = useState(error);
  const [busy, setBusy] = useState(false);
  const [tab, setTab] = useState<string | null>('login');
  useEffect(() => { setLocalError(error); }, [error]);
  const login = async (body: { code: string } | { playerName: string; password: string }) => {
    setBusy(true);
    try {
      await api('/api/auth/login', { method: 'POST', body: JSON.stringify(body) });
      await onLogin();
    } catch (err) {
      setLocalError(err instanceof Error ? err.message : 'Login failed');
    } finally {
      setBusy(false);
    }
  };
  const startSetup = async () => {
    setBusy(true);
    try {
      const result = await api<AuthResult>('/api/auth/setup/start', { method: 'POST', body: JSON.stringify({ playerName }) });
      setSetupToken(result.token || '');
      setSetupMessage(result.message);
      setLocalError('');
    } catch (err) {
      setLocalError(err instanceof Error ? err.message : 'Setup failed');
    } finally {
      setBusy(false);
    }
  };
  const finishSetup = async () => {
    setBusy(true);
    try {
      await api('/api/auth/setup/finish', { method: 'POST', body: JSON.stringify({ token: setupToken, password }) });
      await onLogin();
    } catch (err) {
      setLocalError(err instanceof Error ? err.message : 'Setup failed');
    } finally {
      setBusy(false);
    }
  };
  return (
    <MantineProvider theme={theme} forceColorScheme="dark">
      <Box className="loginShell">
        <Paper p="xl" w={tab === 'server' ? 920 : 400} maw="calc(100vw - 32px)" withBorder>
          <Stack>
            <Group gap="sm"><img src="https://erethon.de/favicon_32.png" alt="" className="brandIcon" /><Title order={1} size="h2">Erethon</Title></Group>
            <Tabs value={tab} onChange={setTab}>
              <Tabs.List grow>
                <Tabs.Tab value="login">Log in</Tabs.Tab>
                <Tabs.Tab value="setup">Set password</Tabs.Tab>
                {serverPanel && <Tabs.Tab value="server">Server</Tabs.Tab>}
              </Tabs.List>
              <Tabs.Panel value="login" pt="md">
                <Stack component="form" onSubmit={(event) => { event.preventDefault(); void login({ code }); }}>
                  <TextInput label="Code from the game" placeholder="Type /web in the game" autoComplete="one-time-code" maxLength={12} value={code} onChange={(event) => setCode(event.currentTarget.value)} />
                  <Button type="submit" loading={busy} disabled={!code.trim()}>Log in with the code</Button>
                </Stack>
                <Divider my="md" label="or" />
                <Stack component="form" onSubmit={(event) => { event.preventDefault(); void login({ playerName, password }); }}>
                  <TextInput label="Minecraft name" autoComplete="username" value={playerName} onChange={(event) => setPlayerName(event.currentTarget.value)} />
                  <PasswordInput label="Web password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.currentTarget.value)} />
                  <Button type="submit" variant="light" loading={busy}>Log in with the password</Button>
                  <a href="?view=docs&page=grundlagen">New to the team? Read this first</a>
                </Stack>
              </Tabs.Panel>
              <Tabs.Panel value="setup" pt="md">
                <Stack>
                  <TextInput label="Minecraft name" value={playerName} onChange={(event) => setPlayerName(event.currentTarget.value)} />
                  <Button variant="light" loading={busy} onClick={startSetup}>Start setup</Button>
                  {setupMessage && <Text size="sm" c="dimmed">{setupMessage}</Text>}
                  {setupToken && <><Code block>{setupToken}</Code><PasswordInput label="New web password" value={password} onChange={(event) => setPassword(event.currentTarget.value)} /><Button loading={busy} onClick={finishSetup}>Finish setup</Button></>}
                </Stack>
              </Tabs.Panel>
              {serverPanel && <Tabs.Panel value="server" pt="md">{serverPanel}</Tabs.Panel>}
            </Tabs>
            {localError && localError !== 'Not authenticated' && <Text c="red" size="sm">{localError}</Text>}
          </Stack>
        </Paper>
      </Box>
    </MantineProvider>
  );
}

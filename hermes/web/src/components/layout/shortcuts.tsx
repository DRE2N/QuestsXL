import { useEffect, useRef } from 'react';
import { Kbd, Modal } from '@mantine/core';

/** Keys in the form `mod+shift+z`. `mod` is Ctrl, or Cmd on a Mac. */
export type Shortcuts = Record<string, (() => void) | undefined>;

/** These also work while a text field has the focus. */
const EVERYWHERE = new Set(['mod+s', 'mod+enter', 'mod+k']);

export function useShortcuts(shortcuts: Shortcuts, enabled: boolean) {
  const current = useRef(shortcuts);
  current.current = shortcuts;
  useEffect(() => {
    if (!enabled) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.defaultPrevented) return;
      const key = [(event.ctrlKey || event.metaKey) && 'mod', event.shiftKey && event.key !== '?' && 'shift', event.altKey && 'alt', event.key.toLowerCase()].filter(Boolean).join('+');
      const run = current.current[key];
      if (!run || (!EVERYWHERE.has(key) && isTyping(event.target))) return;
      // Copying text that is marked on the page stays the job of the browser.
      if (key === 'mod+c' && window.getSelection()?.toString()) return;
      if (document.querySelector('[role="dialog"][aria-modal="true"]')) return;
      event.preventDefault();
      run();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [enabled]);
}

/** Pickers and check boxes have no text of their own to undo or delete. */
function isTyping(target: EventTarget | null) {
  if (!(target instanceof HTMLElement)) return false;
  if (target.isContentEditable || target instanceof HTMLTextAreaElement) return true;
  if (!(target instanceof HTMLInputElement)) return false;
  return !['checkbox', 'radio', 'button'].includes(target.type) && !(target.getAttribute('aria-haspopup') === 'listbox' && target.getAttribute('aria-expanded') !== 'true');
}

const HELP: Array<[string, string]> = [
  ['Ctrl+K', 'Search everything'], ['Ctrl+S', 'Save the draft'], ['Ctrl+Enter', 'Publish'], ['Ctrl+Z', 'Undo'], ['Ctrl+Shift+Z', 'Redo'], ['Ctrl+C', 'Copy the selected step'],
  ['Ctrl+V', 'Paste a step, also from another file'], ['Ctrl+D', 'Duplicate the selected step'], ['Del', 'Delete the selected step'], ['Alt+↑', 'Move the step up'],
  ['Alt+↓', 'Move the step down'], ['Esc', 'Select nothing'], ['?', 'Show this list']
];

export function ShortcutHelp({ opened, onClose }: { opened: boolean; onClose: () => void }) {
  return (
    <Modal opened={opened} onClose={onClose} title="Keyboard shortcuts" size="sm">
      <dl className="shortcutHelp">{HELP.map(([keys, text]) => <div key={keys}><dt>{keys.split('+').map((key) => <Kbd key={key}>{key}</Kbd>)}</dt><dd>{text}</dd></div>)}</dl>
    </Modal>
  );
}

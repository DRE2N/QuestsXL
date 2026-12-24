import { useEffect, useMemo, useRef, useState } from 'react';
import { Box, ColorInput, ColorPicker, Popover, Select, Stack } from '@mantine/core';
import { RichTextEditor } from '@mantine/tiptap';
import { IconBraces, IconPalette } from '@tabler/icons-react';
import Color from '@tiptap/extension-color';
import { TextStyle } from '@tiptap/extension-text-style';
import Underline from '@tiptap/extension-underline';
import { useEditor } from '@tiptap/react';
import StarterKit from '@tiptap/starter-kit';
import type { VariableOption } from '../../api/types';
import { variableSelectData } from '../../catalog/variables';
import { htmlToMiniMessage, miniMessageToTiptapDoc } from '../../lib/minimessagePreview';
import { humanize } from '../../model/labels';
import { FieldLabel } from './FieldLabel';

const MINI_MESSAGE_SWATCHES = [
  { label: 'White', value: '#ffffff' },
  { label: 'Gray', value: '#aaaaaa' },
  { label: 'Dark gray', value: '#555555' },
  { label: 'Green', value: '#55ff55' },
  { label: 'Aqua', value: '#55ffff' },
  { label: 'Yellow', value: '#ffff55' },
  { label: 'Gold', value: '#ffaa00' },
  { label: 'Red', value: '#ff5555' },
  { label: 'Light purple', value: '#ff55ff' }
];

/** A formatted text. The formatting buttons show up while somebody writes. */
export function MiniMessageField({ label, hideLabel = false, value, description, error, disabled, compact = false, placeholders = [], variables = [], onChange }: { label: string; hideLabel?: boolean; value: unknown; description?: string; error?: string; disabled: boolean; compact?: boolean; placeholders?: string[]; variables?: VariableOption[]; onChange: (value: string) => void }) {
  const [color, setColor] = useState('#55ff55');
  const [selectedPlaceholder, setSelectedPlaceholder] = useState<string | null>(null);
  const [selectedVariable, setSelectedVariable] = useState<string | null>(null);
  const [writing, setWriting] = useState(false);
  const leaving = useRef<number>(undefined);
  useEffect(() => () => window.clearTimeout(leaving.current), []);
  const text = value == null ? '' : String(value);
  const placeholderOptions = useMemo(() => {
    return Array.from(new Set(placeholders.flatMap(normalizePlaceholderTokens)))
      .sort((left, right) => left.localeCompare(right))
      .map((placeholder) => ({ value: placeholder, label: placeholder }));
  }, [placeholders]);
  const editor = useEditor({
    extensions: [
      StarterKit,
      Underline,
      TextStyle,
      Color.configure({ types: ['textStyle'] })
    ],
    content: miniMessageToTiptapDoc(text),
    editable: !disabled,
    editorProps: { attributes: { 'aria-label': label } },
    immediatelyRender: false,
    onUpdate: ({ editor: current }) => onChange(htmlToMiniMessage(current.getHTML()))
  });

  useEffect(() => {
    if (!editor) return;
    // Without the second argument Tiptap reports an update, which would mark an untouched file as edited.
    editor.setEditable(!disabled, false);
  }, [disabled, editor]);

  useEffect(() => {
    if (!editor) return;
    if (htmlToMiniMessage(editor.getHTML()) !== text) {
      editor.commands.setContent(miniMessageToTiptapDoc(text), { emitUpdate: false });
    }
  }, [editor, text]);

  const applyColor = (next: string) => {
    setColor(next);
    editor?.chain().focus().setColor(next).run();
  };

  const insertPlaceholder = (next: string | null) => {
    if (!next) return;
    editor?.chain().focus().insertContent(next).run();
    setSelectedPlaceholder(null);
  };

  const insertVariable = (next: string | null) => {
    if (!next) return;
    editor?.chain().focus().insertContent(next).run();
    setSelectedVariable(null);
  };

  return (
    <Box
      // React also reports focus inside of the pickers here, which are elsewhere on the page.
      onFocus={() => { window.clearTimeout(leaving.current); setWriting(!disabled); }}
      onBlur={() => { leaving.current = window.setTimeout(() => setWriting(false), 150); }}>
      {!hideLabel && <FieldLabel label={humanize(label)} hint={description} />}
      <RichTextEditor editor={editor} className={`miniMessageRte ${compact ? 'compactMiniMessageRte' : ''} ${writing ? 'writing' : ''}`}>
        <RichTextEditor.Toolbar sticky={false}>
          <RichTextEditor.ControlsGroup>
            <RichTextEditor.Bold />
            <RichTextEditor.Italic />
            <RichTextEditor.Underline />
            <RichTextEditor.Strikethrough />
            <RichTextEditor.ClearFormatting />
          </RichTextEditor.ControlsGroup>
          <RichTextEditor.ControlsGroup>
            {MINI_MESSAGE_SWATCHES.map((swatch) => (
              <RichTextEditor.Control key={swatch.value} disabled={disabled} onClick={() => applyColor(swatch.value)} aria-label={swatch.label} title={swatch.label}>
                <span className="miniMessageColorSwatch" style={{ background: swatch.value }} />
              </RichTextEditor.Control>
            ))}
            <Popover position="bottom-start" shadow="md" withinPortal disabled={disabled}>
              <Popover.Target>
                <RichTextEditor.Control disabled={disabled} aria-label="Pick custom color" title="Pick custom color">
                  <IconPalette size={16} />
                </RichTextEditor.Control>
              </Popover.Target>
              <Popover.Dropdown>
                <Stack gap="xs">
                  <ColorPicker value={color} onChange={applyColor} format="hex" fullWidth swatches={MINI_MESSAGE_SWATCHES.map((swatch) => swatch.value)} />
                  <ColorInput size="xs" value={color} disabled={disabled} onChange={applyColor} w={220} />
                </Stack>
              </Popover.Dropdown>
            </Popover>
          </RichTextEditor.ControlsGroup>
          {placeholderOptions.length > 0 && (
            <RichTextEditor.ControlsGroup>
              <Select
                aria-label="Insert placeholder"
                placeholder="Insert placeholder"
                data={placeholderOptions}
                value={selectedPlaceholder}
                disabled={disabled}
                searchable
                clearable
                nothingFoundMessage="No placeholders"
                maxDropdownHeight={280}
                w={compact ? 180 : 260}
                size="xs"
                onChange={insertPlaceholder}
              />
            </RichTextEditor.ControlsGroup>
          )}
          {variables.length > 0 && (
            <RichTextEditor.ControlsGroup>
              <Popover position="bottom-start" shadow="md" withinPortal disabled={disabled}>
                <Popover.Target>
                  <RichTextEditor.Control disabled={disabled} aria-label="Insert variable" title="Insert variable">
                    <IconBraces size={16} />
                  </RichTextEditor.Control>
                </Popover.Target>
                <Popover.Dropdown>
                  <Select
                    aria-label="Insert variable"
                    placeholder="Insert variable"
                    data={variableSelectData(variables)}
                    value={selectedVariable}
                    disabled={disabled}
                    searchable
                    clearable
                    nothingFoundMessage="No variables"
                    maxDropdownHeight={280}
                    w={260}
                    size="xs"
                    onChange={insertVariable}
                  />
                </Popover.Dropdown>
              </Popover>
            </RichTextEditor.ControlsGroup>
          )}
        </RichTextEditor.Toolbar>
        <RichTextEditor.Content />
      </RichTextEditor>
      {error && <p className="fieldError">{error}</p>}
    </Box>
  );
}

function normalizePlaceholderTokens(value: string) {
  const tokens = value
    .split(/[\r\n]+/)
    .map((part) => part.trim())
    .filter(Boolean);
  return tokens.length > 0 ? tokens : [value.trim()].filter(Boolean);
}

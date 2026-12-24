import { describe, expect, test } from 'bun:test';
import { bufferFromFile, bufferState, editBuffer, isChanged, isUnsaved, keepMine, newBuffer, publishedBuffer, savedBuffer, takeTheirs, versionsOf } from '../src/model/editBuffers';
import { lineDiff } from '../src/model/lineDiff';

const file = { type: 'events', path: 'Wolves.yml', yaml: 'a: 1', exists: true, version: 'v1' };

describe('edit buffers', () => {
  test('an untouched file has nothing to save or publish', () => {
    const buffer = bufferFromFile(file);
    expect(bufferState(buffer)).toBe('clean');
    expect(isChanged(buffer)).toBe(false);
  });

  test('a draft from the server can be published without another edit', () => {
    const buffer = bufferFromFile({ ...file, draft: { exists: true, yaml: 'a: 2', version: 'd1', author: 'Anna', baseVersion: 'v0' } });
    expect(bufferState(buffer)).toBe('draft');
    expect(isChanged(buffer)).toBe(true);
    expect(isUnsaved(buffer)).toBe(false);
    expect(versionsOf(buffer)).toEqual({ baseVersion: 'v0', draftVersion: 'd1' });
  });

  test('undoing every edit leaves nothing to publish', () => {
    const edited = editBuffer(bufferFromFile(file), 'a: 2');
    expect(bufferState(edited)).toBe('unsaved');
    expect(bufferState(editBuffer(edited, 'a: 1'))).toBe('clean');
  });

  test('saving and publishing', () => {
    const saved = savedBuffer(editBuffer(bufferFromFile(file), 'a: 2'), 'a: 2', 'd1', 'Ben');
    expect(bufferState(saved)).toBe('draft');
    expect(bufferState(editBuffer(saved, 'a: 3'))).toBe('unsaved');
    expect(bufferState(publishedBuffer(saved, 'a: 2'))).toBe('published');
    expect(bufferState(newBuffer('events', 'New.yml', ''))).toBe('unsaved');
  });

  test('solving a conflict', () => {
    const mine = editBuffer(bufferFromFile(file), 'a: 2');
    const conflict = { kind: 'published' as const, yaml: 'a: 9', version: 'v9' };
    expect(keepMine(mine, conflict)).toMatchObject({ yaml: 'a: 2', baseVersion: 'v9' });
    expect(bufferState(takeTheirs(mine, conflict))).toBe('clean');
  });
});

describe('line diff', () => {
  test('shows changed lines with their surroundings', () => {
    const before = Array.from({ length: 20 }, (_, index) => `line ${index}`);
    const after = before.map((line) => line === 'line 10' ? 'changed' : line);
    const diff = lineDiff(before.join('\n'), after.join('\n'), 1);
    expect(diff.map((line) => line.kind)).toEqual(['same', 'removed', 'added', 'same']);
    expect(diff[2]).toEqual({ kind: 'added', text: 'changed', line: 11 });
  });
  test('handles new and equal files', () => {
    expect(lineDiff('', 'a\nb').map((line) => line.kind)).toEqual(['added', 'added']);
    expect(lineDiff('a', 'a')).toEqual([]);
  });
});

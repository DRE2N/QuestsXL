export type DiffLine = { kind: 'same' | 'added' | 'removed' | 'gap'; text: string; line?: number };

/** Lines that changed, with a few unchanged ones around them. */
export function lineDiff(before: string, after: string, context = 3): DiffLine[] {
  const a = before === '' ? [] : before.replace(/\r\n/g, '\n').split('\n');
  const b = after === '' ? [] : after.replace(/\r\n/g, '\n').split('\n');
  let start = 0;
  while (start < a.length && start < b.length && a[start] === b[start]) start++;
  let end = 0;
  while (end < a.length - start && end < b.length - start && a[a.length - 1 - end] === b[b.length - 1 - end]) end++;
  const lines: DiffLine[] = a.slice(0, start).map((text, index) => ({ kind: 'same', text, line: index + 1 }));
  lines.push(...changedLines(a.slice(start, a.length - end), b.slice(start, b.length - end), start));
  b.slice(b.length - end).forEach((text, index) => lines.push({ kind: 'same', text, line: b.length - end + index + 1 }));

  const near = new Array(lines.length).fill(false);
  lines.forEach((line, index) => {
    if (line.kind === 'same') return;
    for (let i = Math.max(0, index - context); i <= Math.min(lines.length - 1, index + context); i++) near[i] = true;
  });
  const result: DiffLine[] = [];
  lines.forEach((line, index) => {
    if (near[index]) result.push(line);
    else if (result.length > 0 && result[result.length - 1].kind !== 'gap') result.push({ kind: 'gap', text: '' });
  });
  if (result[result.length - 1]?.kind === 'gap') result.pop();
  return result;
}

function changedLines(a: string[], b: string[], offset: number): DiffLine[] {
  const removed = (text: string): DiffLine => ({ kind: 'removed', text });
  const added = (text: string, index: number): DiffLine => ({ kind: 'added', text, line: offset + index + 1 });
  // The table grows with both sides, so very large rewrites are shown as one block.
  if (a.length * b.length > 4_000_000) return [...a.map(removed), ...b.map(added)];
  const width = b.length + 1;
  const common = new Uint32Array((a.length + 1) * width);
  for (let i = a.length - 1; i >= 0; i--) {
    for (let j = b.length - 1; j >= 0; j--) {
      common[i * width + j] = a[i] === b[j]
        ? common[(i + 1) * width + j + 1] + 1
        : Math.max(common[(i + 1) * width + j], common[i * width + j + 1]);
    }
  }
  const result: DiffLine[] = [];
  let i = 0, j = 0;
  while (i < a.length || j < b.length) {
    if (i < a.length && j < b.length && a[i] === b[j]) result.push({ kind: 'same', text: a[i++], line: offset + ++j });
    else if (i < a.length && (j >= b.length || common[(i + 1) * width + j] >= common[i * width + j + 1])) result.push(removed(a[i++]));
    else result.push(added(b[j], j++));
  }
  return result;
}

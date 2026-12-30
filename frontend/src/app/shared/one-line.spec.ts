import { oneLine } from './one-line';

/** La ficha guarda el título en una sola línea (rediseño visual §4.5). */
describe('oneLine', () => {
  it('cambia cada salto de línea, con sus espacios alrededor, por un espacio', () => {
    expect(oneLine('Primera\r\n  segunda')).toBe('Primera segunda');
    expect(oneLine('a  \n\n  b')).toBe('a b');
    expect(oneLine('a\n \n\t\nb\rc')).toBe('a b c');
  });

  it('no toca un texto de una sola línea, tampoco sus espacios', () => {
    expect(oneLine('  Diseñar   API ')).toBe('  Diseñar   API ');
    expect(oneLine('')).toBe('');
  });

  it('da lo mismo que la expresión regular de antes', () => {
    const before = (text: string) => text.replace(/\s*[\r\n]+\s*/g, ' ');
    const samples = ['\nabc', 'abc\n', '\n \nabc', 'abc \n \n', ' \n ', '\n', 'a\r\rb', 'x \t\r\n\r\n y z', ' a \n b \n c '];
    for (const text of samples) expect(oneLine(text)).toBe(before(text));
  });

  it('con un texto muy largo de espacios sin salto termina enseguida', () => {
    const text = ' '.repeat(200_000) + 'x';
    const start = performance.now();
    expect(oneLine(text)).toBe(text);
    expect(performance.now() - start).toBeLessThan(200);
  });
});

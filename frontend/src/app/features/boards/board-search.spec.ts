import { matchesSearch, normalizeForSearch, searchMatches, searchStatus } from './board-search';

/** Lo que encuentra el buscador del tablero: lo mismo que el servidor (código o título), y además sin acentos. */
describe('board-search', () => {
  const t = (code: string, title: string) => ({ code, title });

  it('busca el texto dentro del código o del título, sin distinguir mayúsculas', () => {
    expect(matchesSearch(t('WEB-12', 'Portada'), 'web-1')).toBe(true);
    expect(matchesSearch(t('WEB-12', 'Portada'), 'PORTA')).toBe(true);
    expect(matchesSearch(t('WEB-12', 'Portada'), 'tad')).toBe(true);
    expect(matchesSearch(t('WEB-12', 'Portada'), 'ayuda')).toBe(false);
  });

  it('no distingue acentos ni la ñ, en lo escrito ni en la tarea', () => {
    expect(matchesSearch(t('K-1', 'Diseñar la portada'), 'disenar')).toBe(true);
    expect(matchesSearch(t('K-1', 'Revisión'), 'revision')).toBe(true);
    expect(matchesSearch(t('K-1', 'Revision'), 'REVISIÓN')).toBe(true);
    expect(normalizeForSearch('Ñandú')).toBe('nandu');
  });

  it('quita los espacios de los extremos; sin texto no coincide nada', () => {
    expect(matchesSearch(t('K-1', 'Portada'), '  porta  ')).toBe(true);
    expect(matchesSearch(t('K-1', 'Portada'), '   ')).toBe(false);
    expect(searchMatches([t('K-1', 'a')], '')).toEqual([]);
  });

  it('devuelve las que coinciden en el orden recibido', () => {
    const list = [t('K-3', 'Uno'), t('X', 'otro'), t('K-1', 'Dos')];
    expect(searchMatches(list, 'k-').map(x => x.code)).toEqual(['K-3', 'K-1']);
  });

  it('el texto de estado: «2 de 5», «Sin resultados» o nada', () => {
    expect(searchStatus(1, 5, 'k')).toBe('2 de 5');
    expect(searchStatus(0, 0, 'k')).toBe('Sin resultados');
    expect(searchStatus(0, 3, '  ')).toBe('');
  });
});

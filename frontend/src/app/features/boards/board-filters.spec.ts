import type { AssigneeResponse } from '../../core/services/board-api.service';
import {
  ASSIGNED_TO_ME, BoardFilters, COLOR_FILTERS, FilterableTask, NO_ASSIGNEE, NO_FILTERS, activeFilterCount, dueWithinWeek,
  hiddenHitsNote, isFilterOn, keepMembers, matchesFilters, toggleFilter
} from './board-filters';

/**
 * Filtros del tablero (especificación del Hito 3, §10; diseño §10.1; plan de pruebas de 3-5; criterio 10). Las fechas
 * se calculan en la hora del ordenador que corre las pruebas: valen igual en Madrid que en la CI (UTC).
 */

function person(userId: string): AssigneeResponse {
  return { userId, displayName: userId, active: true };
}

function task(overrides: Partial<FilterableTask> = {}): FilterableTask {
  return { priority: 'MEDIUM', color: null, dueDate: null, dueAt: null, archived: false, assignees: [], ...overrides };
}

function filters(overrides: Partial<BoardFilters> = {}): BoardFilters {
  return { ...NO_FILTERS, ...overrides };
}

/** Un momento en la hora del ordenador. */
function local(y: number, m: number, d: number, h = 0, min = 0): number {
  return new Date(y, m - 1, d, h, min).getTime();
}

/** «2027-03-15» de un día en la hora del ordenador. */
function day(y: number, m: number, d: number): string {
  return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
}

const NOW = local(2027, 3, 10, 12, 0);
const ME = 'u-me';

describe('board-filters', () => {
  it('sin nada marcado no filtra nada', () => {
    expect(matchesFilters(task(), NO_FILTERS, NOW, ME)).toBe(true);
    expect(matchesFilters(task({ priority: 'URGENT', color: 'RED', dueDate: day(2020, 1, 1) }), NO_FILTERS, NOW, ME)).toBe(true);
  });

  describe('dentro de un grupo vale cualquiera de lo marcado («o»)', () => {
    it('personas: de Ana o de Luis', () => {
      const f = filters({ people: new Set(['ana', 'luis']) });
      expect(matchesFilters(task({ assignees: [person('ana')] }), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ assignees: [person('bea'), person('luis')] }), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ assignees: [person('bea')] }), f, NOW, ME)).toBe(false);
      expect(matchesFilters(task(), f, NOW, ME)).toBe(false);
    });

    it('prioridades: alta o urgente', () => {
      const f = filters({ priorities: new Set(['HIGH', 'URGENT'] as const) });
      expect(matchesFilters(task({ priority: 'HIGH' }), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ priority: 'URGENT' }), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ priority: 'MEDIUM' }), f, NOW, ME)).toBe(false);
      expect(matchesFilters(task({ priority: 'LOW' }), f, NOW, ME)).toBe(false);
    });

    it('colores: rojo o sin color', () => {
      const f = filters({ colors: new Set(['RED', 'NONE'] as const) });
      expect(matchesFilters(task({ color: 'RED' }), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ color: null }), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ color: 'BLUE' }), f, NOW, ME)).toBe(false);
    });

    it('fechas: vencidas o sin fecha', () => {
      const f = filters({ due: new Set(['OVERDUE', 'NONE'] as const) });
      expect(matchesFilters(task({ dueDate: day(2027, 3, 1) }), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task(), f, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ dueDate: day(2027, 3, 12) }), f, NOW, ME)).toBe(false);
    });
  });

  it('entre grupos tienen que cumplirse todos («y»): de Ana y urgente', () => {
    const f = filters({ people: new Set(['ana']), priorities: new Set(['URGENT'] as const) });
    expect(matchesFilters(task({ assignees: [person('ana')], priority: 'URGENT' }), f, NOW, ME)).toBe(true);
    expect(matchesFilters(task({ assignees: [person('ana')], priority: 'HIGH' }), f, NOW, ME)).toBe(false);
    expect(matchesFilters(task({ assignees: [person('luis')], priority: 'URGENT' }), f, NOW, ME)).toBe(false);
    // Los cuatro grupos a la vez.
    const all = filters({
      people: new Set(['ana']), priorities: new Set(['URGENT'] as const), due: new Set(['NONE'] as const), colors: new Set(['GREEN'] as const)
    });
    const ok = task({ assignees: [person('ana')], priority: 'URGENT', color: 'GREEN' });
    expect(matchesFilters(ok, all, NOW, ME)).toBe(true);
    expect(matchesFilters({ ...ok, color: 'RED' }, all, NOW, ME)).toBe(false);
    expect(matchesFilters({ ...ok, dueDate: day(2027, 3, 1) }, all, NOW, ME)).toBe(false);
  });

  it('«Asignadas a mí» usa el id de quien mira', () => {
    const f = filters({ people: new Set([ASSIGNED_TO_ME]) });
    expect(matchesFilters(task({ assignees: [person(ME)] }), f, NOW, ME)).toBe(true);
    expect(matchesFilters(task({ assignees: [person('ana')] }), f, NOW, ME)).toBe(false);
    expect(matchesFilters(task({ assignees: [person('ana')] }), f, NOW, 'ana')).toBe(true);
    // Sin sesión no hay «mí»: no casa con nadie.
    expect(matchesFilters(task({ assignees: [person(ME)] }), f, NOW, null)).toBe(false);
  });

  it('«Sin responsable» solo casa con las que no tienen ninguno; con una persona, cualquiera de las dos', () => {
    const f = filters({ people: new Set([NO_ASSIGNEE]) });
    expect(matchesFilters(task(), f, NOW, ME)).toBe(true);
    expect(matchesFilters(task({ assignees: [person('ana')] }), f, NOW, ME)).toBe(false);
    const both = filters({ people: new Set([NO_ASSIGNEE, 'ana']) });
    expect(matchesFilters(task(), both, NOW, ME)).toBe(true);
    expect(matchesFilters(task({ assignees: [person('ana')] }), both, NOW, ME)).toBe(true);
    expect(matchesFilters(task({ assignees: [person('luis')] }), both, NOW, ME)).toBe(false);
  });

  describe('fecha límite', () => {
    const overdue = filters({ due: new Set(['OVERDUE'] as const) });
    const week = filters({ due: new Set(['NEXT_7_DAYS'] as const) });
    const none = filters({ due: new Set(['NONE'] as const) });

    it('«Vencidas», con y sin hora, igual que la marca de la tarjeta', () => {
      expect(matchesFilters(task({ dueDate: day(2027, 3, 9) }), overdue, NOW, ME)).toBe(true);
      // Sin hora vence al terminar el día: hoy aún no.
      expect(matchesFilters(task({ dueDate: day(2027, 3, 10) }), overdue, NOW, ME)).toBe(false);
      expect(matchesFilters(task({ dueAt: new Date(NOW - 60_000).toISOString() }), overdue, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ dueAt: new Date(NOW + 60_000).toISOString() }), overdue, NOW, ME)).toBe(false);
      expect(matchesFilters(task(), overdue, NOW, ME)).toBe(false);
    });

    it('«próximos 7 días» va desde ahora hasta dentro de 7 días y no incluye las vencidas', () => {
      expect(matchesFilters(task({ dueDate: day(2027, 3, 10) }), week, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ dueDate: day(2027, 3, 17) }), week, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ dueDate: day(2027, 3, 18) }), week, NOW, ME)).toBe(false);
      expect(matchesFilters(task({ dueDate: day(2027, 3, 9) }), week, NOW, ME)).toBe(false);
      const sevenDays = 7 * 24 * 60 * 60 * 1000;
      expect(matchesFilters(task({ dueAt: new Date(NOW + sevenDays).toISOString() }), week, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ dueAt: new Date(NOW + sevenDays + 60_000).toISOString() }), week, NOW, ME)).toBe(false);
      expect(matchesFilters(task({ dueAt: new Date(NOW - 60_000).toISOString() }), week, NOW, ME)).toBe(false);
      expect(matchesFilters(task(), week, NOW, ME)).toBe(false);
    });

    it('el último día que cuenta sin hora es el de dentro de 7 días, también a última hora', () => {
      const late = local(2027, 3, 10, 23, 59);
      expect(dueWithinWeek(task({ dueDate: day(2027, 3, 17) }), late)).toBe(true);
      expect(dueWithinWeek(task({ dueDate: day(2027, 3, 18) }), late)).toBe(false);
    });

    it('«Sin fecha»: ni día ni hora', () => {
      expect(matchesFilters(task(), none, NOW, ME)).toBe(true);
      expect(matchesFilters(task({ dueDate: day(2027, 3, 12) }), none, NOW, ME)).toBe(false);
      expect(matchesFilters(task({ dueAt: new Date(NOW).toISOString() }), none, NOW, ME)).toBe(false);
    });
  });

  it('el grupo de color tiene los 8 colores y «Sin color» al final', () => {
    expect(COLOR_FILTERS.map(c => c.code)).toEqual(['RED', 'ORANGE', 'YELLOW', 'GREEN', 'TEAL', 'BLUE', 'PURPLE', 'PINK', 'NONE']);
    expect(COLOR_FILTERS.at(-1)).toEqual({ code: 'NONE', label: 'Sin color', cssVar: '--task-color-none' });
  });

  it('marcar y desmarcar devuelve filtros nuevos y cuenta lo marcado en todos los grupos', () => {
    let f = toggleFilter(NO_FILTERS, 'priorities', 'URGENT');
    f = toggleFilter(f, 'people', ASSIGNED_TO_ME);
    f = toggleFilter(f, 'colors', 'NONE');
    f = toggleFilter(f, 'due', 'OVERDUE');
    expect(activeFilterCount(f)).toBe(4);
    expect(isFilterOn(f, 'priorities', 'URGENT')).toBe(true);
    expect(isFilterOn(f, 'priorities', 'HIGH')).toBe(false);
    const off = toggleFilter(f, 'priorities', 'URGENT');
    expect(isFilterOn(off, 'priorities', 'URGENT')).toBe(false);
    expect(activeFilterCount(off)).toBe(3);
    // Los de antes no cambian.
    expect(isFilterOn(f, 'priorities', 'URGENT')).toBe(true);
    expect(activeFilterCount(NO_FILTERS)).toBe(0);
  });

  it('quien sale del tablero deja de estar marcado; «Asignadas a mí» y «Sin responsable» se quedan', () => {
    const f = filters({ people: new Set([ASSIGNED_TO_ME, NO_ASSIGNEE, 'ana', 'luis']), priorities: new Set(['HIGH'] as const) });
    const kept = keepMembers(f, new Set(['ana']));
    expect([...kept.people]).toEqual([ASSIGNED_TO_ME, NO_ASSIGNEE, 'ana']);
    expect(kept.priorities).toBe(f.priorities);
    expect(keepMembers(f, new Set(['ana', 'luis']))).toBe(f);
  });

  it('nota del buscador con las que coinciden pero están ocultas', () => {
    expect(hiddenHitsNote(0)).toBe('');
    expect(hiddenHitsNote(1)).toBe('1 oculta por los filtros');
    expect(hiddenHitsNote(3)).toBe('3 ocultas por los filtros');
  });
});

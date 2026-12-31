import { TestBed } from '@angular/core/testing';
import { Component } from '@angular/core';
import { vi } from 'vitest';
import {
  DeadlineTask, deadlineInputs, dueMoment, formatDueLong, formatDueShort, isOverdue, sameDeadline, toDeadline
} from './deadline';
import { NOW_TICK_MS, injectNow } from './now';
import { showsPriorityOnCard, taskPriorityLabel } from './task-priority';

/**
 * Fecha límite y «Vencida» (diseño técnico del Hito 3, §9.3, y plan de pruebas de 3-2; criterio 5). Lo esperado se
 * calcula en la hora del ordenador que corre las pruebas, así que valen igual en Madrid que en la CI (UTC).
 */

function task(overrides: Partial<DeadlineTask> = {}): DeadlineTask {
  return { dueDate: null, dueAt: null, archived: false, ...overrides };
}

/** Un momento en la hora del ordenador. */
function local(y: number, m: number, d: number, h = 0, min = 0, s = 0, ms = 0): number {
  return new Date(y, m - 1, d, h, min, s, ms).getTime();
}

describe('deadline', () => {
  describe('sin hora: vence al terminar ese día en la hora del ordenador', () => {
    const due = task({ dueDate: '2027-03-15' });

    it('vence a las 00:00 del día siguiente', () => {
      expect(dueMoment(due)).toBe(local(2027, 3, 16));
    });

    it('todo el día 15 aún no está vencida, ni en su último milisegundo', () => {
      expect(isOverdue(due, local(2027, 3, 15, 0, 0))).toBe(false);
      expect(isOverdue(due, local(2027, 3, 15, 23, 59, 59, 999))).toBe(false);
    });

    it('justo al empezar el día 16 ya está vencida', () => {
      expect(isOverdue(due, local(2027, 3, 16))).toBe(true);
      expect(isOverdue(due, local(2028, 1, 1))).toBe(true);
    });

    it('el día del cambio de hora también acaba a las 00:00 locales', () => {
      // 28 de marzo de 2027: en Madrid ese día dura 23 horas; sumar 24 h no daría las 00:00.
      expect(dueMoment(task({ dueDate: '2027-03-27' }))).toBe(local(2027, 3, 28));
      expect(dueMoment(task({ dueDate: '2027-03-28' }))).toBe(local(2027, 3, 29));
    });
  });

  describe('con hora: vence en ese instante', () => {
    const due = task({ dueAt: '2027-03-15T09:30:00Z' });

    it('justo antes no, justo en el momento sí, en cualquier hora del ordenador', () => {
      expect(isOverdue(due, Date.parse('2027-03-15T09:29:59.999Z'))).toBe(false);
      expect(isOverdue(due, Date.parse('2027-03-15T09:30:00Z'))).toBe(true);
    });

    it('el mismo día, pero antes de la hora, todavía no', () => {
      const at = task({ dueAt: new Date(local(2027, 3, 15, 18)).toISOString() });
      expect(isOverdue(at, local(2027, 3, 15, 17, 59))).toBe(false);
      expect(isOverdue(at, local(2027, 3, 15, 18))).toBe(true);
    });
  });

  it('sin fecha nunca está vencida', () => {
    expect(dueMoment(task())).toBeNull();
    expect(isOverdue(task(), local(2099, 1, 1))).toBe(false);
  });

  it('una tarea archivada no se marca nunca', () => {
    expect(isOverdue(task({ dueDate: '2020-01-01', archived: true }), local(2027, 1, 1))).toBe(false);
    expect(isOverdue(task({ dueAt: '2020-01-01T00:00:00Z', archived: true }), local(2027, 1, 1))).toBe(false);
  });

  it('un día que no existe no cuenta como fecha', () => {
    expect(dueMoment(task({ dueDate: '2027-02-30' }))).toBeNull();
  });

  describe('fecha resumida de la tarjeta', () => {
    const in2027 = local(2027, 6, 1);

    it('de este año, sin el año', () => {
      expect(formatDueShort(task({ dueDate: '2027-12-12' }), in2027)).toBe('12 dic');
      expect(formatDueShort(task({ dueDate: '2027-01-05' }), in2027)).toBe('5 ene');
    });

    it('de otro año, con el año', () => {
      expect(formatDueShort(task({ dueDate: '2028-12-12' }), in2027)).toBe('12 dic 2028');
      expect(formatDueShort(task({ dueDate: '2026-12-12' }), in2027)).toBe('12 dic 2026');
    });

    it('con hora, el día en la hora del ordenador y sin la hora', () => {
      expect(formatDueShort(task({ dueAt: new Date(local(2027, 12, 31, 23, 30)).toISOString() }), in2027)).toBe('31 dic');
      expect(formatDueShort(task({ dueAt: new Date(local(2028, 1, 1, 0, 30)).toISOString() }), in2027)).toBe('1 ene 2028');
    });

    it('sin fecha, vacía', () => {
      expect(formatDueShort(task(), in2027)).toBe('');
    });
  });

  it('fecha completa de la ficha, con la hora en la hora del ordenador', () => {
    expect(formatDueLong(task({ dueDate: '2027-03-15' }))).toBe('15 mar 2027');
    expect(formatDueLong(task({ dueAt: new Date(local(2027, 3, 15, 9, 5)).toISOString() }))).toBe('15 mar 2027, 09:05');
    expect(formatDueLong(task())).toBe('');
  });

  describe('campos de la ficha', () => {
    it('se rellenan en la hora del ordenador', () => {
      expect(deadlineInputs(task({ dueDate: '2027-03-15' }))).toEqual({ date: '2027-03-15', time: '' });
      expect(deadlineInputs(task({ dueAt: new Date(local(2027, 3, 16, 0, 30)).toISOString() })))
        .toEqual({ date: '2027-03-16', time: '00:30' });
      expect(deadlineInputs(task())).toEqual({ date: '', time: '' });
    });

    it('sin hora se manda el día; con hora, el instante local en UTC', () => {
      expect(toDeadline('2027-03-15', '')).toEqual({ date: '2027-03-15' });
      expect(toDeadline('2027-03-15', '10:30')).toEqual({ at: new Date(local(2027, 3, 15, 10, 30)).toISOString() });
      expect(toDeadline('2027-07-15', '10:30')).toEqual({ at: new Date(local(2027, 7, 15, 10, 30)).toISOString() });
      expect(toDeadline('2027-07-15', '10:30:00')).toEqual({ at: new Date(local(2027, 7, 15, 10, 30)).toISOString() });
      // Ida y vuelta: lo que se manda vuelve a los mismos campos.
      const sent = toDeadline('2027-11-02', '23:45') as { at: string };
      expect(deadlineInputs(task({ dueAt: sent.at }))).toEqual({ date: '2027-11-02', time: '23:45' });
    });

    it('una fecha incompleta o rara no se manda', () => {
      for (const date of ['', '2027-02-30', '0002-03-15', '0202-03-15', '2027-3-15', '15/03/2027']) {
        expect(toDeadline(date, '')).toBeNull();
      }
      expect(toDeadline('2027-03-15', '25:00')).toBeNull();
      expect(toDeadline('2027-03-15', '9:3')).toBeNull();
    });

    it('lo que ya tiene la tarea no hace falta mandarlo', () => {
      expect(sameDeadline(task({ dueDate: '2027-03-15' }), { date: '2027-03-15' })).toBe(true);
      expect(sameDeadline(task({ dueDate: '2027-03-15' }), { date: '2027-03-16' })).toBe(false);
      expect(sameDeadline(task({ dueAt: '2027-03-15T09:30:00Z' }), { at: '2027-03-15T09:30:00.000Z' })).toBe(true);
      expect(sameDeadline(task({ dueAt: '2027-03-15T09:30:00Z' }), { date: '2027-03-15' })).toBe(false);
      expect(sameDeadline(task({ dueDate: '2027-03-15' }), { at: '2027-03-15T09:30:00.000Z' })).toBe(false);
      expect(sameDeadline(task(), { date: '2027-03-15' })).toBe(false);
    });
  });

  describe('la marca aparece sola al pasar el momento', () => {
    @Component({ standalone: true, template: '{{ overdue() ? "Vencida" : "A tiempo" }}' })
    class ClockComponent {
      readonly now = injectNow();
      overdue(): boolean {
        return isOverdue(task({ dueAt: '2027-03-15T09:30:00Z' }), this.now());
      }
    }

    beforeEach(() => {
      vi.useFakeTimers();
      vi.setSystemTime(new Date('2027-03-15T09:29:45Z'));
    });

    afterEach(() => vi.useRealTimers());

    it('sin recargar, en el siguiente paso del reloj (30 s)', () => {
      const fixture = TestBed.createComponent(ClockComponent);
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toBe('A tiempo');

      vi.advanceTimersByTime(NOW_TICK_MS - 1);
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toBe('A tiempo');

      vi.advanceTimersByTime(1);
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toBe('Vencida');
    });

    it('el reloj se para al cerrar la pantalla', () => {
      const before = vi.getTimerCount();
      const fixture = TestBed.createComponent(ClockComponent);
      const running = vi.getTimerCount();
      expect(running).toBeGreaterThan(before);
      fixture.destroy();
      expect(vi.getTimerCount()).toBe(running - 1);
    });
  });
});

describe('task-priority', () => {
  it('en la tarjeta solo alta y urgente', () => {
    expect(showsPriorityOnCard('LOW')).toBe(false);
    expect(showsPriorityOnCard('MEDIUM')).toBe(false);
    expect(showsPriorityOnCard('HIGH')).toBe(true);
    expect(showsPriorityOnCard('URGENT')).toBe(true);
  });

  it('nombres en español', () => {
    expect(['LOW', 'MEDIUM', 'HIGH', 'URGENT'].map(p => taskPriorityLabel(p as never)))
      .toEqual(['Baja', 'Media', 'Alta', 'Urgente']);
  });
});

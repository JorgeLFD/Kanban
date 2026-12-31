import { ColumnResponse, SwimlaneResponse, TaskResponse } from '../../core/services/board-api.service';
import {
  applyMove, boardRows, deleteColumnQuestion, deleteSwimlaneQuestion, dropTarget, groupKey, groupTasks, moveTarget,
  visibleDropTarget
} from './board-layout';

function column(id: string, position: number): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null,
    version: 0, activeTaskCount: 0, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 0
  };
}

function task(id: string, columnId: string, swimlaneId: string | null, position: number, version = 0): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId, code: id, title: id, position, archived: false, archivedAt: null, archiveOrigin: null,
    createdAt: '', updatedAt: '', version, titleVersion: 0, descriptionVersion: 0, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: []
  };
}

const lane: SwimlaneResponse = { id: 'L1', boardId: 'b', name: 'Equipo', position: 0, version: 0, readOnly: false, taskCount: 0 };
const columns = [column('done', 2), column('todo', 0), column('doing', 1)];

describe('board-layout', () => {
  it('agrupa por columna y swimlane, ordenado por posicion', () => {
    const groups = groupTasks([task('b', 'todo', null, 1), task('a', 'todo', null, 0), task('x', 'todo', 'L1', 0)]);
    expect(groups.get(groupKey('todo', null))!.map(t => t.id)).toEqual(['a', 'b']);
    expect(groups.get(groupKey('todo', 'L1'))!.map(t => t.id)).toEqual(['x']);
  });

  it('sin swimlanes hay una sola fila sin titulo', () => {
    expect(boardRows([], [task('a', 'todo', null, 0)])).toEqual([{ id: null, name: '' }]);
  });

  it('con swimlanes, «Sin asignar» solo aparece si tiene tareas y va al final', () => {
    expect(boardRows([lane], [task('a', 'todo', 'L1', 0)])).toEqual([{ id: 'L1', name: 'Equipo' }]);
    expect(boardRows([lane], [task('a', 'todo', null, 0)]))
      .toEqual([{ id: 'L1', name: 'Equipo' }, { id: null, name: 'Sin asignar' }]);
  });

  it('mientras se arrastra, «Sin asignar» aparece aunque este vacio', () => {
    expect(boardRows([lane], [task('a', 'todo', 'L1', 0)], true))
      .toEqual([{ id: 'L1', name: 'Equipo' }, { id: null, name: 'Sin asignar' }]);
    expect(boardRows([], [], true)).toEqual([{ id: null, name: '' }]);
  });

  it('soltar en el mismo grupo reordena con el indice sin la propia tarea', () => {
    const tasks = [task('a', 'todo', null, 0), task('b', 'todo', null, 1), task('c', 'todo', null, 2, 7)];
    const groups = groupTasks(tasks);
    expect(dropTarget(tasks[2], 'todo', null, 0, groups))
      .toEqual({ expectedVersion: 7, columnId: 'todo', swimlaneId: null, position: 0 });
    expect(dropTarget(tasks[0], 'todo', null, 2, groups)).toEqual(expect.objectContaining({ position: 2 }));
    expect(dropTarget(tasks[1], 'todo', null, 1, groups)).toBeNull();
    // Un indice fuera de rango se limita al final del grupo; si eso es donde ya estaba, no hay movimiento.
    expect(dropTarget(tasks[2], 'todo', null, 9, groups)).toBeNull();
  });

  it('soltar en otra columna o swimlane, incluido «Sin asignar», lleva al indice indicado', () => {
    const tasks = [task('a', 'todo', 'L1', 0), task('d', 'doing', null, 0), task('e', 'doing', null, 1)];
    const groups = groupTasks(tasks);
    expect(dropTarget(tasks[0], 'doing', null, 1, groups))
      .toEqual({ expectedVersion: 0, columnId: 'doing', swimlaneId: null, position: 1 });
    expect(dropTarget(tasks[0], 'done', 'L1', 5, groups)).toEqual(expect.objectContaining({ columnId: 'done', position: 0 }));
    expect(dropTarget(tasks[1], 'todo', 'L1', 0, groups)).toEqual(expect.objectContaining({ swimlaneId: 'L1', position: 0 }));
    expect(dropTarget(tasks[1], 'doing', null, -3, groups)).toBeNull();
  });

  it('aplicar un movimiento en local renumera origen y destino sin tocar el resto', () => {
    const tasks = [task('a', 'todo', null, 0), task('b', 'todo', null, 1), task('d', 'doing', null, 0), task('x', 'done', null, 0)];
    const result = applyMove(tasks, 'a', { expectedVersion: 0, columnId: 'doing', swimlaneId: null, position: 0 });
    const groups = groupTasks(result);
    expect(groups.get(groupKey('todo', null))!.map(t => [t.id, t.position])).toEqual([['b', 0]]);
    expect(groups.get(groupKey('doing', null))!.map(t => [t.id, t.position])).toEqual([['a', 0], ['d', 1]]);
    expect(result.find(t => t.id === 'x')).toBe(tasks[3]);
    expect(applyMove(tasks, 'zz', { expectedVersion: 0, columnId: 'todo', swimlaneId: null, position: 0 })).toBe(tasks);
  });

  it('subir y bajar reordenan dentro del grupo y no salen de sus limites', () => {
    const tasks = [task('a', 'todo', null, 0), task('b', 'todo', null, 1, 4)];
    const groups = groupTasks(tasks);
    expect(moveTarget(tasks[1], 'up', columns, groups))
      .toEqual({ expectedVersion: 4, columnId: 'todo', swimlaneId: null, position: 0 });
    expect(moveTarget(tasks[0], 'up', columns, groups)).toBeNull();
    expect(moveTarget(tasks[1], 'down', columns, groups)).toBeNull();
  });

  it('izquierda y derecha siguen el orden de columnas y llevan al final del mismo swimlane', () => {
    const tasks = [task('a', 'todo', 'L1', 0), task('d', 'doing', 'L1', 0), task('e', 'doing', null, 0)];
    const groups = groupTasks(tasks);
    expect(moveTarget(tasks[0], 'right', columns, groups))
      .toEqual({ expectedVersion: 0, columnId: 'doing', swimlaneId: 'L1', position: 1 });
    expect(moveTarget(tasks[1], 'right', columns, groups))
      .toEqual({ expectedVersion: 0, columnId: 'done', swimlaneId: 'L1', position: 0 });
    expect(moveTarget(tasks[0], 'left', columns, groups)).toBeNull();
  });

  /** Diseño del Hito 3, §10.2: el CDK cuenta entre las visibles; el servidor, en el grupo completo. */
  describe('arrastre y flechas con tarjetas ocultas por los filtros', () => {
    // Grupo «todo»: a b c d e, con b y d ocultas. Visibles: a c e.
    const all = ['a', 'b', 'c', 'd', 'e'].map((id, i) => task(id, 'todo', null, i, i + 10));
    const hidden = new Set(['b', 'd']);
    const groups = groupTasks(all);
    const visible = groupTasks(all.filter(t => !hidden.has(t.id)));
    const byId = (id: string) => all.find(t => t.id === id)!;
    const ids = (g: Map<string, TaskResponse[]>, key = groupKey('todo', null)) => g.get(key)!.map(t => t.id);

    /** Grupos que quedarían tras aplicar el movimiento, o null si no hay movimiento. */
    function after(tasks: TaskResponse[], id: string, columnId: string, index: number,
                   g: Map<string, TaskResponse[]>, v: Map<string, TaskResponse[]>) {
      const move = visibleDropTarget(tasks.find(t => t.id === id)!, columnId, null, index, g, v);
      return move ? groupTasks(applyMove(tasks, id, move)) : null;
    }

    it('sin filtros da exactamente lo mismo que dropTarget, en cualquier grupo e indice', () => {
      const tasks = [task('a', 'todo', null, 0), task('b', 'todo', null, 1), task('c', 'todo', null, 2, 7),
        task('d', 'doing', null, 0), task('e', 'doing', null, 1), task('x', 'todo', 'L1', 0)];
      const g = groupTasks(tasks);
      const cells = [['todo', null], ['doing', null], ['done', null], ['todo', 'L1']] as const;
      for (const t of tasks) {
        for (const [columnId, swimlaneId] of cells) {
          for (let index = -1; index <= 4; index++) {
            expect(visibleDropTarget(t, columnId, swimlaneId, index, g, g)).toEqual(dropTarget(t, columnId, swimlaneId, index, g));
          }
        }
      }
    });

    it('delante de una visible: justo delante de ella en el grupo completo', () => {
      // «e» se suelta delante de «c» (índice 1 entre a y c): queda a b e c d.
      expect(ids(after(all, 'e', 'todo', 1, groups, visible)!)).toEqual(['a', 'b', 'e', 'c', 'd']);
      expect(visibleDropTarget(byId('e'), 'todo', null, 1, groups, visible))
        .toEqual({ expectedVersion: 14, columnId: 'todo', swimlaneId: null, position: 2 });
      // Delante de «a» (índice 0): al principio.
      expect(ids(after(all, 'e', 'todo', 0, groups, visible)!)).toEqual(['e', 'a', 'b', 'c', 'd']);
    });

    it('después de la última visible: justo detrás de ella, no al final del grupo', () => {
      // «a» detrás de «e» (índice 2 entre c y e): queda b c d e a.
      expect(ids(after(all, 'a', 'todo', 2, groups, visible)!)).toEqual(['b', 'c', 'd', 'e', 'a']);
      // Con una oculta detrás de la última visible, la oculta sigue detrás.
      const tail = [...all, task('f', 'todo', null, 5, 20)];
      const tailVisible = groupTasks(tail.filter(t => !hidden.has(t.id) && t.id !== 'f'));
      expect(ids(after(tail, 'a', 'todo', 9, groupTasks(tail), tailVisible)!)).toEqual(['b', 'c', 'd', 'e', 'a', 'f']);
    });

    it('en un grupo sin ninguna visible: al final del grupo completo', () => {
      const tasks = [...all, task('p', 'doing', null, 0), task('q', 'doing', null, 1)];
      const g = groupTasks(tasks);
      const v = groupTasks(tasks.filter(t => !hidden.has(t.id) && t.columnId !== 'doing'));
      expect(visibleDropTarget(byId('c'), 'doing', null, 0, g, v))
        .toEqual({ expectedVersion: 12, columnId: 'doing', swimlaneId: null, position: 2 });
      // En un grupo vacío del todo, la posición 0.
      expect(visibleDropTarget(byId('c'), 'done', null, 0, g, v)).toEqual(expect.objectContaining({ columnId: 'done', position: 0 }));
    });

    it('en otro grupo con ocultas, se coloca junto a la visible vecina', () => {
      // «doing»: p (oculta) q r (oculta) s. Visibles: q y s. «c» se suelta delante de «s» (índice 1).
      const tasks = [...all, task('p', 'doing', null, 0), task('q', 'doing', null, 1), task('r', 'doing', null, 2),
        task('s', 'doing', null, 3)];
      const off = new Set([...hidden, 'p', 'r']);
      const result = after(tasks, 'c', 'doing', 1, groupTasks(tasks), groupTasks(tasks.filter(t => !off.has(t.id))))!;
      expect(ids(result, groupKey('doing', null))).toEqual(['p', 'q', 'r', 'c', 's']);
      expect(ids(result)).toEqual(['a', 'b', 'd', 'e']);
    });

    it('soltarla en su mismo hueco entre las visibles no mueve nada', () => {
      expect(visibleDropTarget(byId('c'), 'todo', null, 1, groups, visible)).toBeNull();
      expect(visibleDropTarget(byId('a'), 'todo', null, 0, groups, visible)).toBeNull();
      expect(visibleDropTarget(byId('e'), 'todo', null, 2, groups, visible)).toBeNull();
    });

    it('las ocultas conservan su orden entre sí y respecto a las visibles que no se mueven', () => {
      let moves = 0;
      for (const id of ['a', 'c', 'e']) {
        for (let index = 0; index <= 2; index++) {
          const result = after(all, id, 'todo', index, groups, visible);
          if (!result) continue;
          moves++;
          expect(ids(result).filter(x => x !== id)).toEqual(['a', 'b', 'c', 'd', 'e'].filter(x => x !== id));
        }
      }
      expect(moves).toBe(6);
    });

    it('↑ y ↓ saltan las ocultas y van junto a la visible anterior o siguiente', () => {
      // «c» sube delante de «a» (salta «b») y baja detrás de «e» (salta «d»).
      expect(moveTarget(byId('c'), 'up', columns, groups, visible))
        .toEqual({ expectedVersion: 12, columnId: 'todo', swimlaneId: null, position: 0 });
      const down = moveTarget(byId('c'), 'down', columns, groups, visible)!;
      expect(ids(groupTasks(applyMove(all, 'c', down)))).toEqual(['a', 'b', 'd', 'e', 'c']);
      // «a» no puede subir ni «e» bajar: no hay más visibles.
      expect(moveTarget(byId('a'), 'up', columns, groups, visible)).toBeNull();
      expect(moveTarget(byId('e'), 'down', columns, groups, visible)).toBeNull();
      // Sin filtros, un puesto arriba.
      expect(moveTarget(byId('c'), 'up', columns, groups)).toEqual(expect.objectContaining({ position: 1 }));
    });

    it('← y → siguen llevando la tarea al final del grupo completo de la columna contigua', () => {
      const tasks = [...all, task('p', 'doing', null, 0), task('q', 'doing', null, 1)];
      const v = groupTasks(tasks.filter(t => !hidden.has(t.id) && t.id !== 'q'));
      expect(moveTarget(byId('c'), 'right', columns, groupTasks(tasks), v))
        .toEqual({ expectedVersion: 12, columnId: 'doing', swimlaneId: null, position: 2 });
    });
  });

  it('la confirmacion de borrado dice cuantas tareas se pierden o pasan a «Sin asignar»', () => {
    expect(deleteColumnQuestion({ ...column('Hecho', 0), totalTaskCount: 0 })).toContain('No tiene tareas.');
    expect(deleteColumnQuestion({ ...column('Hecho', 0), totalTaskCount: 3 }))
      .toBe('¿Eliminar la columna Hecho? Se eliminaran definitivamente sus 3 tareas, activas y archivadas. No se podra deshacer.');
    expect(deleteSwimlaneQuestion({ ...lane, taskCount: 1 })).toBe('¿Eliminar el swimlane Equipo? Su tarea pasara a «Sin asignar».');
    expect(deleteSwimlaneQuestion({ ...lane, taskCount: 4 })).toContain('Sus 4 tareas pasaran a «Sin asignar».');
  });
});

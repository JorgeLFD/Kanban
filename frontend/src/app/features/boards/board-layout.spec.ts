import { ColumnResponse, SwimlaneResponse, TaskResponse } from '../../core/services/board-api.service';
import {
  applyMove, boardRows, deleteColumnQuestion, deleteSwimlaneQuestion, dropTarget, groupKey, groupTasks, moveTarget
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

  it('la confirmacion de borrado dice cuantas tareas se pierden o pasan a «Sin asignar»', () => {
    expect(deleteColumnQuestion({ ...column('Hecho', 0), totalTaskCount: 0 })).toContain('No tiene tareas.');
    expect(deleteColumnQuestion({ ...column('Hecho', 0), totalTaskCount: 3 }))
      .toBe('¿Eliminar la columna Hecho? Se eliminaran definitivamente sus 3 tareas, activas y archivadas. No se podra deshacer.');
    expect(deleteSwimlaneQuestion({ ...lane, taskCount: 1 })).toBe('¿Eliminar el swimlane Equipo? Su tarea pasara a «Sin asignar».');
    expect(deleteSwimlaneQuestion({ ...lane, taskCount: 4 })).toContain('Sus 4 tareas pasaran a «Sin asignar».');
  });
});

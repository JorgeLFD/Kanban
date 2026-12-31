import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { ToastsComponent } from './toasts';
import { MAX_TOASTS, ToastService } from '../../core/services/toast.service';

/**
 * Avisos flotantes (petición del PO, 31/12/2026): sustituyen a las bandas que empujaban el tablero hacia abajo. Éxito
 * en verde y se va a los 5 s; advertencia en ámbar, a los 10 s; error en rojo, hasta que se cierra con el aspa.
 */
describe('Avisos flotantes', () => {
  let service: ToastService;

  async function create() {
    await TestBed.configureTestingModule({ imports: [ToastsComponent] }).compileComponents();
    service = TestBed.inject(ToastService);
    const fixture = TestBed.createComponent(ToastsComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      el,
      render: () => fixture.detectChanges(),
      items: () => [...el.querySelectorAll<HTMLElement>('.toast')]
    };
  }

  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('el de éxito es verde, se anuncia sin interrumpir y se va solo a los 5 segundos', async () => {
    const t = await create();
    service.success('Tarea creada.');
    t.render();
    const [toast] = t.items();
    expect(toast.classList).toContain('toast-success');
    expect(toast.getAttribute('role')).toBe('status');
    expect(toast.textContent).toContain('Hecho: Tarea creada.');
    vi.advanceTimersByTime(4_999);
    t.render();
    expect(t.items()).toHaveLength(1);
    vi.advanceTimersByTime(1);
    t.render();
    expect(t.items()).toHaveLength(0);
  });

  it('el de advertencia es ámbar y se va a los 10 segundos', async () => {
    const t = await create();
    service.warning('La columna supera su límite WIP.');
    t.render();
    expect(t.items()[0].classList).toContain('toast-warning');
    expect(t.items()[0].getAttribute('role')).toBe('status');
    expect(t.items()[0].textContent).toContain('Atención:');
    vi.advanceTimersByTime(9_999);
    t.render();
    expect(t.items()).toHaveLength(1);
    vi.advanceTimersByTime(1);
    t.render();
    expect(t.items()).toHaveLength(0);
  });

  it('el de error es rojo, se anuncia al momento y no se va hasta que se cierra con el aspa', async () => {
    const t = await create();
    service.error('No se puede conectar con el servidor.');
    t.render();
    const [toast] = t.items();
    expect(toast.classList).toContain('toast-error');
    expect(toast.getAttribute('role')).toBe('alert');
    expect(toast.textContent).toContain('Error: No se puede conectar con el servidor.');
    vi.advanceTimersByTime(10 * 60_000);
    t.render();
    expect(t.items()).toHaveLength(1);
    const close = toast.querySelector<HTMLButtonElement>('.toast-close')!;
    expect(close.getAttribute('aria-label')).toBe('Cerrar el aviso');
    close.click();
    t.render();
    expect(t.items()).toHaveLength(0);
  });

  it('cualquiera se puede cerrar antes de tiempo con el aspa', async () => {
    const t = await create();
    service.success('Uno.');
    service.warning('Dos.');
    t.render();
    t.items()[0].querySelector<HTMLButtonElement>('.toast-close')!.click();
    t.render();
    expect(t.items().map(i => i.textContent!.trim())).toEqual(['Atención: Dos.×']);
  });

  it('con el ratón o el foco encima no se va, y al salir vuelve a contar el tiempo entero', async () => {
    const t = await create();
    service.success('Tarea creada.');
    t.render();
    const toast = t.items()[0];
    vi.advanceTimersByTime(4_000);
    toast.dispatchEvent(new MouseEvent('mouseenter'));
    vi.advanceTimersByTime(60_000);
    t.render();
    expect(t.items()).toHaveLength(1);
    toast.dispatchEvent(new MouseEvent('mouseleave'));
    vi.advanceTimersByTime(4_999);
    t.render();
    expect(t.items()).toHaveLength(1);
    vi.advanceTimersByTime(1);
    t.render();
    expect(t.items()).toHaveLength(0);

    service.success('Otra.');
    t.render();
    t.items()[0].dispatchEvent(new FocusEvent('focusin', { bubbles: true }));
    vi.advanceTimersByTime(60_000);
    t.render();
    expect(t.items()).toHaveLength(1);
    t.items()[0].dispatchEvent(new FocusEvent('focusout', { bubbles: true }));
    vi.advanceTimersByTime(5_000);
    t.render();
    expect(t.items()).toHaveLength(0);
  });

  it('el mismo aviso otra vez no se apila: queda uno y vuelve a contar', async () => {
    const t = await create();
    service.success('Tarea archivada.');
    vi.advanceTimersByTime(4_000);
    service.success('Tarea archivada.');
    t.render();
    expect(t.items()).toHaveLength(1);
    vi.advanceTimersByTime(4_999);
    t.render();
    expect(t.items()).toHaveLength(1);
    vi.advanceTimersByTime(1);
    t.render();
    expect(t.items()).toHaveLength(0);
  });

  it(`como mucho ${MAX_TOASTS} a la vez: al llegar otro se va el más antiguo`, async () => {
    const t = await create();
    for (let i = 1; i <= MAX_TOASTS + 1; i++) service.error(`Fallo ${i}.`);
    t.render();
    const texts = t.items().map(i => i.querySelector('.toast-message')!.textContent!.trim());
    expect(texts).toEqual(['Error: Fallo 2.', 'Error: Fallo 3.', 'Error: Fallo 4.', 'Error: Fallo 5.']);
  });

  it('están en una zona propia con nombre, fuera del contenido de la página', async () => {
    const t = await create();
    const region = t.el.querySelector('section.toasts')!;
    expect(region.getAttribute('aria-label')).toBe('Avisos');
  });
});

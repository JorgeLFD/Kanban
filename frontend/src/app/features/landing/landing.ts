import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LogoComponent } from '../../shared/logo/logo';

/** Color de las píldoras del tablero dibujado (landing.scss). */
type Pill = 'red' | 'blue' | 'yellow' | 'purple' | 'green' | 'pink';

/** Lo que la aplicación ya hace (rediseño visual §4.1): nada que todavía no exista. */
interface Feature {
  title: string;
  text: string;
  color: Pill;
}

/**
 * Página de presentación, pública: la ve quien abre la dirección principal sin sesión (rediseño visual §4.1, R1). Con
 * sesión, la dirección principal es la lista de tableros (guestGuard).
 */
@Component({
  selector: 'app-landing',
  imports: [RouterLink, LogoComponent],
  templateUrl: './landing.html'
})
export class LandingComponent {
  readonly features: Feature[] = [
    { title: 'Columnas y swimlanes', color: 'red', text: 'Ordena el trabajo por fases y, si quieres, por equipos o temas. Arrastra las tareas de un sitio a otro.' },
    { title: 'Límites WIP', color: 'yellow', text: 'Marca cuántas tareas caben en cada columna. Kanbanana avisa cuando se supera o, si lo pides, no deja pasar de ahí.' },
    { title: 'Cambios al momento', color: 'blue', text: 'Lo que mueve una persona lo ven las demás sin recargar la página.' },
    { title: 'Miembros y permisos', color: 'purple', text: 'Invita a tu equipo al tablero y decide qué puede hacer cada uno, de solo mirar a gestionarlo todo.' },
    { title: 'Archivo', color: 'green', text: 'Retira tareas y columnas del tablero sin perderlas, y búscalas o recupéralas cuando las necesites.' }
  ];

  /** Tablero dibujado: solo ilustración, sin datos de nadie. Cada tarjeta es el color de su píldora. */
  readonly artColumns: { name: string; tone: 'todo' | 'doing' | 'done'; cards: Pill[] }[] = [
    { name: 'Por hacer', tone: 'todo', cards: ['red', 'blue'] },
    { name: 'En curso', tone: 'doing', cards: ['yellow'] },
    { name: 'Hecho', tone: 'done', cards: ['purple', 'blue', 'pink'] }
  ];
}

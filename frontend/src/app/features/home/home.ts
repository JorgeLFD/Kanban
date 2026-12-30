import { Component, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { BoardApiService, BoardResponse } from '../../core/services/board-api.service';
import { ApiErrorService } from '../../core/services/api-error.service';
import { FlashMessageService } from '../../core/services/flash-message.service';
import { accessLabel } from '../boards/board-permissions';
import { formatDay } from '../../shared/format-date';

/** Para comparar nombres sin mayúsculas ni acentos: «Diseño» encaja con «diseno». */
function fold(text: string): string {
  return text.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase().trim();
}

/**
 * Lista de tableros (rediseño visual §4.3; especificación v0.4 §3.2): los activos en tarjetas con su descripción,
 * propietario, última modificación y tipo de acceso; los archivados en su propio apartado; y un filtro por nombre que
 * funciona en la pantalla, sin pedir nada al servidor.
 */
@Component({
  selector: 'app-home',
  standalone: true,
  imports: [RouterLink, ReactiveFormsModule, NgTemplateOutlet],
  templateUrl: './home.html',
  styleUrl: './home.scss'
})
export class HomeComponent implements OnInit {
  readonly authService = inject(AuthService);
  private readonly boardApi = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly router = inject(Router);
  private readonly flash = inject(FlashMessageService);
  private readonly injector = inject(Injector);
  private readonly newBoardName = viewChild<ElementRef<HTMLInputElement>>('newBoardName');

  readonly boards = signal<BoardResponse[]>([]);
  readonly archivedBoards = signal<BoardResponse[]>([]);
  /** Ya llegó la lista: hasta entonces no se dice «Todavía no hay tableros». */
  readonly loaded = signal(false);
  readonly boardsError = signal<string | null>(null);
  /** Aviso que deja otra pantalla al volver aqui, p. ej. «Ya no eres miembro de este tablero». */
  readonly notice = signal<string | null>(null);
  /** Texto del filtro por nombre. */
  readonly filter = signal('');
  /** El campo del nombre del tablero nuevo está abierto. */
  readonly creating = signal(false);
  readonly accessLabel = accessLabel;
  readonly formatDay = formatDay;
  readonly newBoard = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(255)] })
  });

  /** Solo un usuario crea tableros; el ADMIN de la plataforma no (ADR-004). */
  readonly canCreate = computed(() => this.authService.user()?.role === 'USER');
  readonly isAdmin = computed(() => this.authService.user()?.role === 'ADMIN');
  readonly visibleBoards = computed(() => this.matching(this.boards()));
  readonly visibleArchived = computed(() => this.matching(this.archivedBoards()));

  ngOnInit(): void {
    this.notice.set(this.flash.take());
    this.boardApi.listBoards().subscribe({
      next: list => {
        this.boards.set(list.active);
        this.archivedBoards.set(list.archived);
        this.loaded.set(true);
      },
      error: (err: HttpErrorResponse) => this.boardsError.set(this.apiError.getMessage(err))
    });
  }

  /** «Tú» si el tablero es de quien mira; si no, el nombre del propietario, o nada si el servidor no lo envía. */
  ownerLabel(board: BoardResponse): string | null {
    if (board.ownerId === this.authService.user()?.id) return 'Tú';
    return board.ownerDisplayName;
  }

  openCreate(): void {
    this.creating.set(true);
    // Cuando Angular ya ha pintado el campo, el cursor entra en el.
    afterNextRender(() => this.newBoardName()?.nativeElement.focus(), { injector: this.injector });
  }

  closeCreate(): void {
    this.creating.set(false);
    this.newBoard.reset();
  }

  createBoard(): void {
    if (this.newBoard.invalid) return;
    this.boardsError.set(null);
    this.boardApi.createBoard(this.newBoard.getRawValue().name.trim()).subscribe({
      next: board => this.router.navigate(['/boards', board.id]),
      error: (err: HttpErrorResponse) => this.boardsError.set(this.apiError.getMessage(err))
    });
  }

  private matching(list: BoardResponse[]): BoardResponse[] {
    const q = fold(this.filter());
    return q ? list.filter(board => fold(board.name).includes(q)) : list;
  }
}

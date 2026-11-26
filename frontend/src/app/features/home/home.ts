import { Component, OnInit, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { BoardApiService, BoardResponse } from '../../core/services/board-api.service';
import { ApiErrorService } from '../../core/services/api-error.service';

@Component({
  selector: 'app-home',
  standalone: true,
  imports: [RouterLink, ReactiveFormsModule],
  templateUrl: './home.html',
  styleUrl: './home.scss'
})
export class HomeComponent implements OnInit {
  readonly authService = inject(AuthService);
  private readonly boardApi = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly router = inject(Router);

  readonly boards = signal<BoardResponse[]>([]);
  readonly archivedBoards = signal<BoardResponse[]>([]);
  readonly boardsError = signal<string | null>(null);
  readonly newBoard = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(255)] })
  });

  ngOnInit(): void {
    this.boardApi.listBoards().subscribe({
      next: list => { this.boards.set(list.active); this.archivedBoards.set(list.archived); },
      error: (err: HttpErrorResponse) => this.boardsError.set(this.apiError.getMessage(err))
    });
  }

  createBoard(): void {
    if (this.newBoard.invalid) return;
    this.boardsError.set(null);
    this.boardApi.createBoard(this.newBoard.getRawValue().name.trim()).subscribe({
      next: board => this.router.navigate(['/boards', board.id]),
      error: (err: HttpErrorResponse) => this.boardsError.set(this.apiError.getMessage(err))
    });
  }

  logout(): void {
    this.authService.logout().subscribe({
      error: () => {
        // El servicio ya maneja la navegacion y limpieza del estado
        // incluso en caso de error. No hay accion adicional aqui.
      }
    });
  }
}

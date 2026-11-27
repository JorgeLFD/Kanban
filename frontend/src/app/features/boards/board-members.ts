import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  BoardApiService,
  BoardProfileResponse,
  BoardResponse,
  MemberCandidateResponse,
  MemberResponse
} from '../../core/services/board-api.service';
import { ApiErrorService } from '../../core/services/api-error.service';
import { AuthService } from '../../core/services/auth.service';
import {
  BoardPermission, MemberProfile, PERMISSION_GROUPS, PERMISSION_LOST_MESSAGE, accessLabel, can, canLeave,
  canTransferOwnership, profileFor, sortPermissions
} from './board-permissions';

/** Alta de un candidato o cambio de permisos de un miembro, con los permisos que se van marcando. */
type Editor = { mode: 'add'; candidate: MemberCandidateResponse } | { mode: 'edit'; member: MemberResponse };

/**
 * Lista de miembros de un tablero y su gestion (especificacion 2b §6 y §7; diseno §4 y §6.2).
 *
 * La ven todos los miembros y el ADMIN. Cada parte de la gestion aparece solo con su permiso:
 * anadir y retirar con MEMBERS_MANAGE; cambiar permisos y anadir «A medida» con PERMISSIONS_MANAGE (PO-5);
 * pasar la propiedad solo el propietario. Nadie se toca a si mismo ni al propietario.
 *
 * El servidor comprueba todo otra vez. Si rechaza (alguien cambio algo entretanto, o le quitaron el permiso a quien
 * gestiona), se muestra el motivo, sin reintento, y se releen la lista y el tablero.
 */
@Component({
  selector: 'app-board-members',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './board-members.html',
  styleUrl: './board-members.scss'
})
export class BoardMembersComponent implements OnInit {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);

  readonly board = input.required<BoardResponse>();
  /** Cerrar el dialogo. */
  readonly closed = output<void>();
  /** Algo cambio en el tablero (miembros, propietario) o el servidor rechazo: la pantalla relee el tablero. */
  readonly boardChanged = output<void>();
  /** Quien mira quiere salir del tablero; lo hace la pantalla, que es quien navega. */
  readonly leave = output<void>();

  readonly members = signal<MemberResponse[]>([]);
  readonly profiles = signal<BoardProfileResponse[]>([]);
  readonly candidates = signal<MemberCandidateResponse[] | null>(null);
  readonly editor = signal<Editor | null>(null);
  /** Permisos marcados en el editor. */
  readonly draft = signal<BoardPermission[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);

  readonly groups = PERMISSION_GROUPS;
  readonly accessLabel = accessLabel;
  readonly searchForm = this.fb.nonNullable.group({ q: [''] });

  readonly canAddOrRemove = computed(() => can(this.board(), 'MEMBERS_MANAGE'));
  readonly canChangePermissions = computed(() => can(this.board(), 'PERMISSIONS_MANAGE'));
  readonly canTransfer = computed(() => canTransferOwnership(this.board()));
  readonly canLeave = computed(() => canLeave(this.board()));
  /** Se eligio «A medida» en el selector: se muestra asi aunque lo marcado coincida con un perfil fijo. */
  private readonly customChosen = signal(false);
  /** Perfil que corresponde a lo marcado: fijo si coincide exactamente, si no «A medida» (PO-1). */
  readonly draftProfile = computed<MemberProfile>(() => profileFor(this.draft(), this.profiles()));
  readonly selectedProfile = computed<MemberProfile>(() => this.customChosen() ? 'CUSTOM' : this.draftProfile());
  /** Las casillas sueltas solo con PERMISSIONS_MANAGE; con solo MEMBERS_MANAGE se anade con un perfil fijo (PO-5). */
  readonly canEditCheckboxes = computed(() => this.canChangePermissions());
  /** Perfiles que se pueden elegir en el editor: «A medida» solo si se pueden marcar casillas. */
  readonly profileOptions = computed(() => {
    const fixed = this.profiles().map(p => p.code as MemberProfile);
    return this.canEditCheckboxes() ? [...fixed, 'CUSTOM' as MemberProfile] : fixed;
  });

  ngOnInit(): void {
    this.api.listProfiles().subscribe({
      next: profiles => this.profiles.set(profiles),
      error: (err: HttpErrorResponse) => this.error.set(this.apiError.getMessage(err))
    });
    this.reload();
  }

  /** Relee la lista. Se llama tambien desde la pantalla al recibir un aviso de miembros. */
  reload(): void {
    this.api.listMembers(this.board().id).subscribe({
      next: members => {
        this.members.set(members);
        this.loading.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.loading.set(false);
        this.error.set(this.apiError.getMessage(err));
      }
    });
  }

  isSelf(member: MemberResponse): boolean {
    return member.userId === this.auth.user()?.id;
  }

  /** Nadie se cambia sus propios permisos ni toca al propietario (especificacion 2b §6, reglas 1 y 2). */
  canEditMember(member: MemberResponse): boolean {
    return this.canChangePermissions() && !member.owner && !this.isSelf(member);
  }

  canRemoveMember(member: MemberResponse): boolean {
    return this.canAddOrRemove() && !member.owner && !this.isSelf(member);
  }

  canTransferTo(member: MemberResponse): boolean {
    return this.canTransfer() && !member.owner && member.active;
  }

  // ------------------------------------------------------------------ anadir

  searchCandidates(): void {
    const q = this.searchForm.getRawValue().q.trim();
    this.clearMessages();
    if (q.length < 2) {
      this.error.set('Escribe al menos 2 letras del nombre o del usuario.');
      return;
    }
    this.api.searchMemberCandidates(this.board().id, q).subscribe({
      next: candidates => this.candidates.set(candidates),
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  chooseCandidate(candidate: MemberCandidateResponse): void {
    this.clearMessages();
    this.editor.set({ mode: 'add', candidate });
    this.customChosen.set(false);
    this.draft.set(this.profilePermissions('READER'));
  }

  // ------------------------------------------------------------------ editor de permisos

  openEdit(member: MemberResponse): void {
    this.clearMessages();
    this.editor.set({ mode: 'edit', member });
    this.customChosen.set(false);
    this.draft.set([...member.permissions]);
  }

  closeEditor(): void {
    this.editor.set(null);
  }

  /** El perfil elegido rellena las casillas; «A medida» deja lo marcado como esta. */
  selectProfile(code: string): void {
    this.customChosen.set(code === 'CUSTOM');
    if (code === 'CUSTOM') return;
    this.draft.set(this.profilePermissions(code));
  }

  isChecked(permission: BoardPermission): boolean {
    return this.draft().includes(permission);
  }

  toggle(permission: BoardPermission, checked: boolean): void {
    const next = new Set(this.draft());
    if (checked) next.add(permission); else next.delete(permission);
    this.draft.set(sortPermissions(next));
  }

  submitEditor(): void {
    const current = this.editor();
    if (!current) return;
    const permissions = sortPermissions(this.draft());
    const boardId = this.board().id;
    this.clearMessages();
    if (current.mode === 'add') {
      const name = current.candidate.displayName;
      this.run(this.api.addMember(boardId, current.candidate.userId, permissions), `${name} se ha añadido al tablero.`, () => {
        this.candidates.set(null);
        this.searchForm.reset({ q: '' });
      });
      return;
    }
    const member = current.member;
    if (sameSet(member.permissions, permissions)) {
      this.closeEditor();
      return;
    }
    this.run(this.api.updateMemberPermissions(boardId, member, permissions), `Permisos de ${member.displayName} actualizados.`);
  }

  // ------------------------------------------------------------------ retirar, pasar la propiedad, salir

  remove(member: MemberResponse): void {
    if (!confirm(`¿Retirar a ${member.displayName} del tablero? Dejará de verlo al momento.`)) return;
    this.clearMessages();
    this.run(this.api.removeMember(this.board().id, member), `${member.displayName} ya no es miembro del tablero.`);
  }

  transferTo(member: MemberResponse): void {
    const board = this.board();
    if (!confirm(`¿Pasar la propiedad de «${board.name}» a ${member.displayName}?\n\n`
      + `${member.displayName} tendrá todos los permisos. Tú seguirás como miembro con todos los permisos, `
      + 'pero el nuevo propietario podrá recortártelos o retirarte.')) return;
    this.clearMessages();
    this.run(this.api.transferOwnership(board, member.userId), `${member.displayName} es ahora el propietario del tablero.`);
  }

  requestLeave(): void {
    if (!confirm(`¿Salir del tablero «${this.board().name}»? Dejarás de verlo y solo podrá volver a añadirte alguien con permiso.`)) return;
    this.leave.emit();
  }

  /**
   * Ejecuta una escritura de miembros. Bien o mal, se releen la lista y el tablero (la cifra de miembros y, si cambio
   * algo propio, los permisos). No reintenta nunca: un 409 o un 403 se explican y la lista vuelve a la realidad.
   */
  private run(request: Observable<unknown>, message: string, onSuccess?: () => void): void {
    this.busy.set(true);
    request.subscribe({
      next: () => {
        this.busy.set(false);
        this.closeEditor();
        onSuccess?.();
        this.notice.set(message);
        this.reload();
        this.boardChanged.emit();
      },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  private fail(err: HttpErrorResponse): void {
    this.busy.set(false);
    this.closeEditor();
    this.error.set(err.status === 403 ? PERMISSION_LOST_MESSAGE : this.apiError.getMessage(err));
    this.reload();
    this.boardChanged.emit();
  }

  private profilePermissions(code: string): BoardPermission[] {
    return [...(this.profiles().find(p => p.code === code)?.permissions ?? [])];
  }

  private clearMessages(): void {
    this.error.set(null);
    this.notice.set(null);
  }
}

function sameSet(a: readonly string[], b: readonly string[]): boolean {
  return a.length === b.length && a.every(x => b.includes(x));
}

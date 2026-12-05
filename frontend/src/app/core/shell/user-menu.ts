import { Component } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatMenu, MatMenuItem, MatMenuTrigger } from '@angular/material/menu';
import { RouterLink } from '@angular/router';

// The menu at the right of the top bar: who is using the app, and the way in or out
@Component({
  selector: 'iv-user-menu',
  imports: [MatIcon, MatIconButton, MatMenu, MatMenuItem, MatMenuTrigger, RouterLink],
  template: `
    <button matIconButton type="button" aria-label="User menu" [matMenuTriggerFor]="menu">
      <mat-icon>account_circle</mat-icon>
    </button>
    <mat-menu #menu="matMenu" xPosition="before">
      <a mat-menu-item routerLink="/login">
        <mat-icon aria-hidden="true">login</mat-icon>
        <span>Log in</span>
      </a>
    </mat-menu>
  `,
})
export class UserMenu {}

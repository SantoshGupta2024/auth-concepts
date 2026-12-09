import { Routes } from '@angular/router';
import { authGuard } from './auth/auth.guard';
import { AdminComponent } from './pages/admin.component';
import { CookieModeComponent } from './pages/cookie-mode.component';
import { InspectorComponent } from './pages/inspector.component';
import { LoginComponent } from './pages/login.component';
import { ProfileComponent } from './pages/profile.component';
import { TransferComponent } from './pages/transfer.component';

export const routes: Routes = [
  { path: 'login', component: LoginComponent },
  { path: 'profile', component: ProfileComponent, canActivate: [authGuard] },
  { path: 'admin', component: AdminComponent, canActivate: [authGuard] },
  { path: 'transfer', component: TransferComponent, canActivate: [authGuard] },
  { path: 'inspector', component: InspectorComponent },
  { path: 'cookie-mode', component: CookieModeComponent },
  { path: '', pathMatch: 'full', redirectTo: 'login' },
  { path: '**', redirectTo: 'login' }
];

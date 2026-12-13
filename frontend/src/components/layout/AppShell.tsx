import { Outlet } from 'react-router-dom';
import { AppNavbar } from './AppNavbar';
import { AppFooter } from './AppFooter';

export function AppShell() {
  return (
    <div className="min-h-screen flex flex-col bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100 transition-colors">
      <AppNavbar />
      <main className="flex-1 flex flex-col w-full">
        <Outlet />
      </main>
      <AppFooter />
    </div>
  );
}

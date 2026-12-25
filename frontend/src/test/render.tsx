import { render } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import type { ReactElement } from 'react';
import { ToastProvider } from '../components/Toast';

export function renderWithProviders(ui: ReactElement, options: { route?: string } = {}) {
  const route = options.route ?? '/';
  return render(
    <MemoryRouter initialEntries={[route]}>
      <ToastProvider>
        <Routes>
          <Route path="*" element={ui} />
        </Routes>
      </ToastProvider>
    </MemoryRouter>,
  );
}

import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Layout } from './components/Layout';
import { ToastProvider } from './components/Toast';
import { OverviewPage } from './pages/OverviewPage';
import { TerritoriesPage } from './pages/TerritoriesPage';
import { ProvincesPage } from './pages/ProvincesPage';
import { PipelinePage } from './pages/PipelinePage';
import { DataQualityPage } from './pages/DataQualityPage';

export default function App() {
  return (
    <BrowserRouter>
      <ToastProvider>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<OverviewPage />} />
            <Route path="/territories" element={<TerritoriesPage />} />
            <Route path="/provinces" element={<ProvincesPage />} />
            <Route path="/pipeline" element={<PipelinePage />} />
            <Route path="/data-quality" element={<DataQualityPage />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </ToastProvider>
    </BrowserRouter>
  );
}

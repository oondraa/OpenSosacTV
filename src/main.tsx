import { StrictMode } from 'react';
import { IconContext } from '@phosphor-icons/react';
import { createRoot } from 'react-dom/client';
import '@fontsource-variable/geist';
import './ui/styles/app.css';
import { ServicesProvider } from './app';
import { App } from './ui/App';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {/* Ikony: Phosphor Fill všude (výběr ze vzorníku, sada B). */}
    <IconContext.Provider value={{ weight: 'fill' }}>
      <ServicesProvider>
        <App />
      </ServicesProvider>
    </IconContext.Provider>
  </StrictMode>,
);

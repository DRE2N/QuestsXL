import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import '@mantine/core/styles.css';
import '@mantine/tiptap/styles.css';
import './styles.css';
import './components/qxl/graph/graph.css';
import './components/qxl/panel.css';

createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);

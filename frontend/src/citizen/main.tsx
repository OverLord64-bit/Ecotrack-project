import React from 'react';
import ReactDOM from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import { SessionProvider } from '../shared/session';
import { citizenApi } from './api';
import { App } from './App';
import '../styles.css';

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <BrowserRouter basename="/citizen">
      <SessionProvider api={citizenApi}>
        <App />
      </SessionProvider>
    </BrowserRouter>
  </React.StrictMode>,
);

import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './App';
import { errorText } from './api';
import { login, startSession } from './auth';
import './styles.css';

const container = document.getElementById('root');
if (!container) {
  throw new Error('#root element missing');
}
const root = createRoot(container);

startSession()
  .then((identity) => {
    // null: the browser is on its way to Keycloak's login page
    if (identity) {
      root.render(
        <StrictMode>
          <App identity={identity} />
        </StrictMode>,
      );
    }
  })
  .catch((e: unknown) => {
    root.render(
      <div className="login-error" role="alert">
        <h1>Railway Console</h1>
        <p>Sign-in failed: {errorText(e)}</p>
        <button type="button" onClick={() => void login()}>
          Sign in again
        </button>
      </div>,
    );
  });

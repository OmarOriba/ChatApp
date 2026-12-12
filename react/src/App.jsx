import { useEffect } from 'react';
import shell from './chat-shell.html?raw';
import './styles.css';
import './theme.css';
import { bindAppearanceControls } from './appearance.js';

/**
 * React owns the application mount point and renders the existing WhatUp UI.
 * The chat client is loaded after the markup exists so its WebSocket handlers
 * can attach to the same controls used by the current Spring Boot frontend.
 */
export default function App() {
  useEffect(() => {
    let cancelled = false;
    bindAppearanceControls();
    import('./legacy-client.js').catch((error) => {
      if (!cancelled) console.error('Could not start the WhatUp chat client.', error);
    });
    return () => { cancelled = true; };
  }, []);

  return <div dangerouslySetInnerHTML={{ __html: shell }} />;
}

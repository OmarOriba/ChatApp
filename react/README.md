# React frontend

The React/Vite source for WhatUp! lives in this folder. `src/App.jsx` mounts the existing WhatUp interface inside React; the current chat client is retained in `src/legacy-client.js` so WebSocket login, messaging, receipts, contacts, and groups continue to work.

## Development

Run the Spring Boot server from the repository root in one terminal:

```powershell
.\mvnw.cmd spring-boot:run
```

In a second terminal:

```powershell
cd react
npm install
npm run dev
```

Open the Vite address shown in the terminal (normally `http://localhost:5173`). API, WebSocket, and static asset requests proxy to Spring Boot on port 8080.

## Build for Spring Boot

```powershell
cd react
npm install
npm run build
```

Vite writes the React entry page and its bundled files to `src/main/resources/static` without clearing that folder, preserving the logo, stats dashboard, and existing server resources. Start Spring Boot and open `http://localhost:8080` to use the built React frontend.

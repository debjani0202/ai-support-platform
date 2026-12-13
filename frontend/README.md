# AI Support Platform — Frontend Client

The frontend client for the **AI Support Ticket Management Platform** is a Single-Page Application (SPA) built with **React 18**, **TypeScript**, **Vite**, and **Tailwind CSS**, deployed on **Cloudflare Pages** at [https://ai-support-platform-frontend.pages.dev](https://ai-support-platform-frontend.pages.dev) with a same-origin **Cloudflare Pages Functions** API proxy (`frontend/functions/api/[[catchall]].ts`).

---

## 1. Architecture Overview

The client and edge-proxy workspace follows a feature- and layer-based modular structure:

```
frontend/
├── functions/
│   └── api/
│       └── [[catchall]].ts # Cloudflare Pages Functions same-origin /api/* reverse proxy
├── public/
│   ├── _redirects          # Cloudflare Pages / Netlify SPA fallback rule
│   └── _routes.json        # Cloudflare Pages Functions routing ("include": ["/api/*"])
└── src/
    ├── assets/             # UI illustrations and static image assets
    ├── components/         # Reusable UI primitives, layout shell, modals, badges, notifications
    │   ├── common/         # BrandLogo, ThemeToggle
    │   ├── dashboard/      # CustomerDashboardView
    │   ├── landing/        # Public landing page sections
    │   ├── layout/         # AppShell, AppNavbar, AppFooter, AuthLayout
    │   ├── notifications/  # NotificationBell (30s unread-count polling)
    │   ├── tickets/        # Ticket modals, attachments, comments, audit timeline
    │   └── ui/             # Button, Card, Input primitives
    ├── context/            # AuthContext and ThemeContext providers
    ├── hooks/              # Custom React hooks (useAuth)
    ├── lib/                # Utilities, Zod schemas, and Axios API service clients
    │   ├── api/            # Domain-scoped API modules (auth, tickets, ai, notifications, etc.)
    │   ├── utils/          # Formatting, class merging, and JWT decoding utilities
    │   └── validation/     # Typed Zod validation schemas (ticket, auth)
    ├── pages/              # Lazy-loaded pages (public, auth, dashboard, tickets, notifications, profile, admin, error)
    ├── routes/             # AppRoutes (React.lazy + Suspense) and PublicRoute/ProtectedRoute/AdminRoute guards
    ├── test/               # Vitest integration and component test suites
    └── types/              # TypeScript domain interfaces, enums, and API contracts
```

### Key Architectural Patterns:
- **Application Shell & Role-Aware Navigation (`AppShell`):** Protected pages render inside `AppShell` (`AppNavbar` + `<Outlet />` + `AppFooter`), providing sticky navigation, role-scoped links (`My Tickets`, `Assigned Tickets`, `All Tickets`, `Agent Requests`), user dropdown menu, and a responsive mobile drawer.
- **Theme Management (`ThemeContext` & `ThemeToggle`):** Supports `'light' | 'dark' | 'system'` theme preferences persisted in `localStorage` under `ai_support_theme_preference`. Tracks OS `prefers-color-scheme: dark` changes, toggles the `dark` class and `colorScheme` on `document.documentElement`, and synchronizes Sonner toast themes via `ThemedToaster`.
- **Polling-Based Notifications (`NotificationBell` & `NotificationsPage`):** `NotificationBell` polls `GET /api/notifications/unread-count` every 30 seconds and fetches the 5 most recent notifications when opened. `NotificationsPage` provides paginated notification history (`size: 15`), `All` / `Unread Only` filtering, and mark-as-read actions.
- **Component State & API Integration:** Uses React Context (`AuthContext`, `ThemeContext`) and standard React hooks (`useState`, `useEffect`, `useCallback`) with centralized Axios (`1.7.9`) service clients.
- **Form Handling & Validation:** Built with **React Hook Form** (`7.54.0`), `@hookform/resolvers` (`3.9.1`), and typed **Zod** (`3.24.0`) schemas.
- **Role-Based Routing (`AppRoutes`):** Lazy-loaded pages wrapped in `Suspense`, guarded by `PublicRoute` (redirects authenticated users to `/dashboard`), `ProtectedRoute` (redirects unauthenticated users to `/login`), and `AdminRoute` (restricts `/admin/agent-requests` to `ADMIN`, redirecting others to `/403`).
- **Resilient API Client (`src/lib/api/client.ts`):** Centralized Axios client with Bearer token injection (excluding public auth/health endpoints), in-tab request queueing on 401 errors, cross-tab refresh coordination (`navigator.locks` with `localStorage` fallback), auth-epoch cancellation, and `withCredentials: true` for `HttpOnly` refresh cookies.

---

## 2. Technology Stack

| Category | Technology | Version | Purpose |
| :--- | :--- | :--- | :--- |
| **Core Framework** | React | 18.3.1 | Component-based declarative UI library |
| **Language** | TypeScript | 5.6.2 | Strict static type checking |
| **Build Tooling** | Vite | 6.0.3 | Build bundling and HMR development server |
| **Routing** | React Router DOM | 6.28.0 | Declarative client-side SPA routing and lazy routes |
| **HTTP Client** | Axios | 1.7.9 | Promise-based HTTP client with 401 refresh interceptors |
| **Styling** | Tailwind CSS | 3.4.17 | Utility-first CSS framework with class-based dark mode |
| **UI Primitives** | Radix UI | `@radix-ui/react-dialog` 1.1.2<br>`@radix-ui/react-dropdown-menu` 2.1.2 | Accessible headless dialog and dropdown primitives |
| **Form Validation** | React Hook Form & Zod | 7.54.0 / 3.24.0 | Typed form state management and schema validation (`@hookform/resolvers` 3.9.1) |
| **Testing** | Vitest, Testing Library & jsdom | 2.1.9 / 16.3.3 / 30.1.3 | Unit, component, proxy, and auth integration testing |
| **Icons, Dates & Toasts** | Lucide React, date-fns & Sonner | 0.468.0 / 4.1.0 / 1.7.1 | UI iconography, relative/formatted timestamps, and themed toasts |
| **Linting** | ESLint & typescript-eslint | ^9.19.0 / ^8.22.0 | Static TypeScript and React Hooks linting |

---

## 3. Prerequisites

Before setting up the frontend locally, ensure you have installed:
- **Node.js:** `24.15.0` recommended (matches `.github/workflows/ci.yml` and `jsdom` `30.1.3` compatibility)
- **npm:** Included with Node.js
- **Backend Service:** A running instance of the Spring Boot backend on `http://localhost:8080` (or running via Docker Compose).

Verify your installed versions:
```bash
node -v
npm -v
```

---

## 4. Installation

Navigate to the `frontend` directory and install the project dependencies:

```bash
cd frontend
npm install
```

---

## 5. Environment Configuration

The application uses Vite environment variables (`import.meta.env`) prefixed with `VITE_`.

### Configuration Files
- `.env.development`: Sets `VITE_API_BASE_URL=/api` for local development.
- `.env.production`: Leaves `VITE_API_BASE_URL=` blank so production builds fall back to relative `/api` requests routed through the same-origin Cloudflare Pages Functions proxy.

### Supported Variables

| Variable | Default (Dev) | Production (Cloudflare Pages) | Description |
| :--- | :--- | :--- | :--- |
| `VITE_API_BASE_URL` | `/api` | Blank (falls back to `/api`) | Base URL for backend API calls in Axios (`apiClient`) |

### Local Development Setup
In local development, `VITE_API_BASE_URL` defaults to `/api`. The built-in Vite development server automatically proxies all `/api` requests to the local backend on `http://localhost:8080`. No manual configuration is required for standard local development.

If your backend is running on a different port or host during development, you can override this in `.env.development.local`:
```bash
# Example override (optional):
VITE_API_BASE_URL=/api
```

---

## 6. Starting the Development Server

To launch the Vite development server with Hot Module Replacement (HMR):

```bash
npm run dev
```

The application will start at:
```text
http://localhost:5173
```

Open the URL in your browser to access the application.

---

## 7. Running Frontend Tests

The test suite uses **Vitest** and **React Testing Library** with a simulated browser DOM environment (`jsdom`).

### Run all tests once (CI mode):
```bash
npm run test:run
```

### Run tests in interactive watch mode:
```bash
npm run test
```

### Run linter:
```bash
npm run lint
```

*(Note: CI runs `npm run test:run` and `npm run build` on Node.js `24.15.0` via `.github/workflows/ci.yml`.)*

---

## 8. Creating a Production Build

To compile TypeScript and bundle the application for production:

```bash
npm run build
```

This runs `tsc -b` (TypeScript type check) followed by `vite build`. Output assets are generated in the `frontend/dist/` directory:
- Optimized JavaScript bundles with code-split route chunks.
- Minified CSS assets.
- Production index HTML file.

### Preview the production build locally:
To test the production build locally before deployment:
```bash
npm run preview
```
The preview server starts on `http://localhost:4173` and preserves the `/api` proxy to `http://localhost:8080`.

---

## 9. Backend API Integration & Proxy Configuration

### Development Proxy (`vite.config.ts`)
During local development, browser security prevents cross-origin cookie sharing between `http://localhost:5173` and `http://localhost:8080` unless CORS is configured. To provide seamless local communication, Vite proxies API calls:

```typescript
// vite.config.ts
server: {
  port: 5173,
  proxy: {
    '/api': {
      target: 'http://localhost:8080',
      changeOrigin: true,
    },
  },
}
```

This ensures requests sent to `/api/*` are forwarded directly to the Spring Boot backend while maintaining the same origin for cookies.

### Production API Integration (Cloudflare Pages Functions Same-Origin Proxy)
In production (`https://ai-support-platform-frontend.pages.dev`), the browser **does not** send requests directly to the Render backend URL:
1. `frontend/.env.production` leaves `VITE_API_BASE_URL=` blank, so `apiClient` in `src/lib/api/client.ts` resolves `baseURL` to relative `/api`.
2. Same-origin `/api/*` requests are intercepted by the Cloudflare Pages Function in [`functions/api/[[catchall]].ts`](functions/api/%5B%5Bcatchall%5D%5D.ts).
3. The Pages Function strips untrusted forwarding headers (`X-Forwarded-*`, `X-Real-IP`, `X-Proxy-Secret`, `X-Real-Client-IP`), validates `CF-Connecting-IP`, sets `X-Proxy-Secret` (`PROXY_SECRET`), `X-Real-Client-IP`, `X-Forwarded-For`, `X-Forwarded-Host`, and `X-Forwarded-Proto`, and forwards the request to `BACKEND_URL` (the Render service).
4. Set-Cookie headers from Render are preserved back to the browser on the Cloudflare Pages origin, keeping `HttpOnly`, `SameSite=Lax`, `Secure` refresh cookies strictly same-origin while preventing direct unproxied traffic to Render.

---

## 10. Authentication & Session Management

The frontend utilizes a dual-token authentication flow across the same-origin proxy:

```
[Browser Client]               [Vite / Pages Functions Proxy]               [Spring Boot Backend]
       |                                     |                                       |
       |--- POST /api/auth/login ----------->|--- (prod: + X-Proxy-Secret) --------->|
       |<-- JSON: { accessToken, user } -----|<-- JSON + Set-Cookie: refreshToken ---|
       |    + Cookie: refreshToken           |    (HttpOnly, SameSite=Lax, Secure*)  |
       |                                     |                                       |
       |--- Protected API Call (Bearer) ---->|--- (+ X-Proxy-Secret) --------------->|
       |<-- 401 Unauthorized (Expired) ------|<-- 401 Unauthorized ------------------|
       |                                     |                                       |
       |--- POST /api/auth/refresh-token --->|--- (Cookie + X-Proxy-Secret) -------->|
       |<-- JSON: { accessToken } -----------|<-- Rotated refreshToken Cookie -------|
       |                                     |                                       |
       |--- Retries Queued Protected Call -->|-------------------------------------->|
       |<-- 200 OK (Success) ----------------|<-- 200 OK ----------------------------|
```
*(\*`Secure` is `true` in production and `false` on local HTTP dev; cookie path is `/api/auth`.)*

1. **Access Token & Session Storage:** Short-lived HS256 JWT access tokens (`15`-minute expiration) and user profile/role metadata are persisted in `localStorage` under `ai_support_session` and held in `AuthContext` state, enabling session restoration across page loads and cross-tab sync via `storage` events. The access token is attached as `Authorization: Bearer <token>` on protected requests (public auth and health endpoints are excluded).
2. **HttpOnly Refresh Token Cookie:** Persistent SHA-256-hashed refresh tokens (`7`-day default expiration) are delivered via `HttpOnly`, `SameSite=Lax` (`Secure` in production) cookies scoped to `/api/auth` and sent with `withCredentials: true`. JavaScript cannot read the refresh token cookie directly, though access tokens reside in `localStorage`.
3. **Transparent 401 Interceptor & Cross-Tab Locking:** When an access token expires, `src/lib/api/client.ts`:
   - Queues concurrent in-flight requests behind a single-flight mutex (`isRefreshing`).
   - Coordinates multi-tab refresh via the Web Locks API (`navigator.locks.request('auth_refresh_lock', ...)`) with a `localStorage` jitter fallback and backend `409 TOKEN_ALREADY_ROTATED` 5-second grace recovery.
   - Calls `/api/auth/refresh-token` using the `HttpOnly` cookie, updates `ai_support_session`, and replays queued requests.
4. **Session Termination & Anomaly Detection:** On explicit logout or terminal `401` refresh failure, the client increments the auth epoch (`bumpAuthEpoch()`), clears `localStorage`, dispatches `auth:session-expired`, and redirects to `/login`.

---

## 11. SPA Routing & Deployment Fallbacks

The frontend is a Single-Page Application using HTML5 History API (`react-router-dom`). In an SPA, routes such as `/tickets/1` or `/dashboard` exist purely on the client side.

### The Deep-Linking Problem
If a user bookmarks or refreshes a URL like `https://ai-support-platform-frontend.pages.dev/tickets/123`, a static file server without SPA routing rules would look for a physical file and return `404 Not Found`.

### Supported Deployment Rules
1. **Cloudflare Pages (Active Production Setup) / Netlify (`frontend/public/_redirects`):**
   ```text
   /*    /index.html   200
   ```
   API requests under `/api/*` are scoped to the Pages Function via `frontend/public/_routes.json` (`"include": ["/api/*"]`) and handled by `frontend/functions/api/[[catchall]].ts`, never falling back into `/index.html`.
2. **Vercel Template (`frontend/vercel.json`):**
   ```json
   {
     "rewrites": [
       { "source": "/(.*)", "destination": "/index.html" }
     ]
   }
   ```
3. **Nginx (Self-Hosted):**
   Configure your Nginx server block to use `try_files`:
   ```nginx
   location / {
       try_files $uri $uri/ /index.html;
   }
   ```

---

## 12. Common Setup & Troubleshooting

### Issue 1: "Network Error" on API Calls
- **Symptom:** Login or ticket retrieval fails with an immediate network error in the browser console.
- **Cause:** The backend Spring Boot application is not running or unreachable.
- **Solution:** Ensure the backend is running on `http://localhost:8080`. Verify backend health by visiting `http://localhost:8080/api/health`.

### Issue 2: Cookies Not Being Sent (401 on Refresh)
- **Symptom:** Token refresh fails repeatedly during local development.
- **Cause:** Directly calling `http://localhost:8080` from `http://localhost:5173` without going through the Vite proxy or without `withCredentials: true`.
- **Solution:** Ensure `VITE_API_BASE_URL` is set to `/api` so requests route through Vite's local reverse proxy.

### Issue 3: Port Collision (`Port 5173 is in use`)
- **Symptom:** Vite attempts to start on port `5174` or fails.
- **Cause:** Another terminal session or dev server is already running on port `5173`.
- **Solution:** Terminate the competing process or specify an alternative port:
  ```bash
  npm run dev -- --port 5175
  ```

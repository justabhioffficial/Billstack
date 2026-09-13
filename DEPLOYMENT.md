# BillStack Production Deployment Guide

## 🏗️ Production Architecture Diagram

```
                        ┌─────────────────────────────────────┐
                        │          Cloudflare CDN / DNS       │
                        │       (app.billstack.com)           │
                        └──────────────────┬──────────────────┘
                                           │
                                           ▼
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                              Full-Stack Container Host                                 │
│                                (Docker / AWS ECS / Render)                             │
│                                                                                        │
│   ┌───────────────────────┐      ┌────────────────────────┐    ┌───────────────────┐   │
│   │  Frontend (NGINX)     │─────▶│  Spring Boot API       │───▶│  MySQL 8.0 DB     │   │
│   │  (Port 80/5173)       │      │  (Port 8080)           │    │  (Port 3306)      │   │
│   └───────────────────────┘      └────────────────────────┘    └───────────────────┘   │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 🐳 Option 1: Full-Stack Docker Deployment (Recommended)

Run Frontend, Backend API, MySQL 8.0, and phpMyAdmin with a single command:

```bash
docker-compose up -d --build
```

### Accessing Services
- **Web App Frontend**: [http://localhost](http://localhost) (Port 80)
- **Backend REST API**: [http://localhost:8080](http://localhost:8080)
- **Swagger Documentation**: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- **phpMyAdmin Database Manager**: [http://localhost:8081](http://localhost:8081)

---

## ☁️ Option 2: Cloud PaaS Deployment (Render / Railway / Vercel)

### Step 1: Push Code to GitHub
Your repository is connected to:
`https://github.com/justabhioffficial/Billstack.git`

### Step 2: Deploy Database & Backend (Railway / Render)
1. Create a new project on [Railway.app](https://railway.app) or [Render.com](https://render.com).
2. Add a **MySQL Database** plugin.
3. Connect your GitHub repository `justabhioffficial/Billstack`.
4. Set the Root Directory to `backend/`.
5. Environment Variables to configure:
   ```env
   SPRING_PROFILES_ACTIVE=mysql
   DATABASE_URL=jdbc:mysql://<MYSQL_HOST>:<PORT>/<DATABASE>?useSSL=false
   DATABASE_USERNAME=<DB_USER>
   DATABASE_PASSWORD=<DB_PASSWORD>
   RAZORPAY_KEY_ID=<YOUR_KEY>
   RAZORPAY_KEY_SECRET=<YOUR_SECRET>
   ```

### Step 3: Deploy Frontend (Netlify / Cloudflare Pages)

#### Option A: Netlify Deployment
1. Log in to [Netlify](https://app.netlify.com).
2. Click **Add new site** > **Import an existing project**.
3. Select GitHub repository `justabhioffficial/Billstack`.
4. Set **Base directory** to `frontend`.
5. Set **Build command** to `npm run build`.
6. Set **Publish directory** to `dist`.
7. Click **Deploy site**! Netlify will automatically apply configuration rules from `frontend/netlify.toml`.

#### Option B: Cloudflare Pages Deployment
1. Go to [Cloudflare Dashboard](https://dash.cloudflare.com) > **Workers & Pages**.
2. Click **Create Application** > **Pages** > **Connect to Git**.
3. Select repository `justabhioffficial/Billstack`.
4. Set Framework Preset to **Vite**.
5. Set Root Directory to `frontend`.
6. Build Command: `npm run build`
7. Output Directory: `dist`
8. Alternatively, deploy directly from CLI:
   ```bash
   cd frontend
   npm run deploy:cf
   ```


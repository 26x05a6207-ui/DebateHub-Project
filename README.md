# DebateHub

A lightweight virtual debate and discussion platform built with Java 17 and browser-native HTML, CSS and JavaScript. It requires no third-party Java libraries.

## Features

- Account registration and login; the first registered account is the administrator.
- Debate topics and For/Against argument posts.
- Comments on arguments, argument voting (toggle on/off), and audience polls.
- Rule-based argument coach, feedback, reports, points, streaks, badges and leaderboard.
- Admin moderation for topics, arguments, reports and feedback.
- **Admin resource uploads:** PDF (`.pdf`), Word (`.doc`) and Word Open XML (`.docx`) files, up to 10 MB each. Uploaded files are listed for users to open/download.

## Requirements

- JDK 17 or newer
- A modern web browser

## Run locally

From the project root:

```bash
java Server.java
```

Open <http://localhost:8080>. To use another port:

```bash
# Linux/macOS
PORT=9000 java Server.java

# Windows PowerShell
$env:PORT=9000
java Server.java
```

The first account registered on a fresh data store is assigned the `admin` role. Register this account before allowing other users to register. The application stores data in `debatehub.db` and uploaded files in `uploads/`; keep these files backed up if you need to preserve application data.

## Admin document upload

1. Sign in with the administrator account.
2. Open **Admin** from the navigation bar.
3. Select a PDF, DOC or DOCX file (maximum 10 MB).
4. Select **Upload document**.
5. The uploaded resource appears in the admin resource list and on the home page for users to open/download.

Only the administrator can call the upload endpoint. The server restricts extensions to PDF/DOC/DOCX and assigns a random stored filename.

## User workflow

1. Register or log in.
2. Choose a topic from the home page.
3. Submit an argument and select **For** or **Against**.
4. Comment on arguments, vote for other users' arguments, or participate in the topic poll.
5. Use the dashboard and leaderboard to view participation points and achievements.

## API overview

| Endpoint | Purpose |
| --- | --- |
| `POST /api/register` | Register; first account becomes admin |
| `POST /api/login` | Log in |
| `POST /api/state` | Read current application state |
| `POST /api/topic` | Create a debate topic |
| `POST /api/argument` | Post an argument |
| `POST /api/comment` | Comment on an argument |
| `POST /api/vote` | Toggle a vote on another user's argument |
| `POST /api/poll` | Vote For/Against in a topic poll |
| `POST /api/upload` | Admin-only multipart upload of PDF/DOC/DOCX |
| `POST /api/logout` | End the current session |

Authenticated API requests use the `X-Token` request header. The upload endpoint accepts a multipart field named `file`.

## Project structure

```text
DebateHub/
├── Server.java
├── README.md
├── .gitignore
├── web/
│   └── index.html
├── docs/
│   ├── DebateHub_Project_Report.docx
│   └── IMPLEMENTATION_GUIDE.md
└── uploads/                 # created at runtime; do not commit user uploads
```

## GitHub: create a new repository

Create an **empty** repository on GitHub (do not initialize it with a README, license or .gitignore), then run from this folder:

```bash
git init
git add .
git commit -m "Initial DebateHub implementation"
git branch -M main
git remote add origin https://github.com/<YOUR-USERNAME>/<NEW-REPOSITORY>.git
git push -u origin main
```

Replace the remote URL with the URL shown by GitHub. Never put a GitHub password or personal access token in source files.

## Notes and limitations

- This is a small, file-backed demo application, not a production deployment.
- Sessions are held in memory and reset when the server restarts.
- The upload size limit is 10 MB per file. Uploaded content is stored locally under `uploads/`.
- For public production use, add HTTPS, stronger session lifecycle controls, malware scanning/content validation, CSRF protection, database-backed storage and deployment-specific backup/access policies.

# DebateHub – Implementation and User Guide

## 1. Project summary

DebateHub is a browser-based debate platform. The Java HTTP server exposes a small form-encoded API and serves the web client. The client is plain HTML, CSS and JavaScript.

## 2. Implemented user capabilities

- Register and log in.
- Browse and search debate topics.
- Create a topic.
- Post an argument on either the **For** or **Against** side.
- Comment on an existing argument.
- Vote for another user's argument; clicking again removes the vote.
- Vote in the topic-level For/Against poll.
- Submit feedback and report an argument.
- View dashboard achievements and the leaderboard.

The server checks that a referenced topic or argument exists before accepting argument posts, comments and reports. Users cannot vote for their own arguments.

## 3. Admin capabilities

The first account registered in a fresh data store is assigned the `admin` role. Admin users can access the Admin navigation item and moderation controls.

### Document upload

The Admin page accepts:
- PDF: `.pdf`
- Microsoft Word binary format: `.doc`
- Microsoft Word Open XML format: `.docx`

Each file is limited to 10 MB. The browser submits the file as multipart form data to `POST /api/upload` with the active session token in `X-Token`. The server verifies that the request belongs to an administrator, checks the file extension and size, generates a random storage filename and writes the file under `uploads/`. Metadata (original display name, file type, byte size, uploader ID and upload date) is saved in the application data store.

The uploaded resources are listed in the Admin page and on the home page. Users can open or download them through the generated `/uploads/<stored-file>` path.

## 4. Run the application

Install JDK 17 or newer, open a terminal in the project root and run:

```bash
java Server.java
```

Visit `http://localhost:8080`. The `PORT` environment variable can override the default port.

## 5. Data and file storage

- `debatehub.db`: serialized application records.
- `uploads/`: uploaded PDF and Word documents.
- `Server.java`: HTTP server, authentication, application actions and persistence.
- `web/index.html`: browser UI and client-side interactions.

Back up both `debatehub.db` and `uploads/` to preserve the application's data and uploaded resources. Do not commit private user uploads or the live database to a public source repository.

## 6. Verification checklist

The implementation was compiled with JDK 17 and the upload endpoint was exercised locally using a multipart PDF test file. Before a class/demo submission, also verify these scenarios in the browser:

1. First registered user receives the admin role.
2. A non-admin user cannot access the upload endpoint.
3. Admin can upload a PDF, DOC and DOCX file.
4. An unsupported extension and a file larger than 10 MB are rejected.
5. Uploaded resources appear in the Admin and home page resource lists.
6. A resource link opens the uploaded file.
7. Users can post arguments, comment, vote and remove their vote.
8. Users cannot vote for their own arguments.

## 7. GitHub publication

Create a new empty GitHub repository and follow the commands in the root `README.md`. Keep runtime data (`debatehub.db` and `uploads/`) out of version control. Add the GitHub remote URL supplied by GitHub before pushing.

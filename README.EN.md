# MediShift

Read this in Spanish: [README.md](README.md)

MediShift is a web app for managing medical shifts and appointments at healthcare facilities. It provides separate workspaces for administrators, doctors, and patients.

> **Academic integrity.** MediShift is an academic and portfolio project. If you are a student, copying this project, in whole or in part, and submitting it as your own work may violate your institution's code of conduct. The author is not responsible for any resulting penalties.

## Features

- Manage staff, tags, departments, subdepartments, and consultation rooms with role-based permissions.
- View a monthly shift calendar with approval, reopening, and version history. The calendar includes staff absences and public holidays.
- Let doctors schedule their own shifts when enabled by their institution. Optionally generate shifts by department with checks for scheduling conflicts and working-hour limits.
- Register and manage patient records, with optional national ID (DNI) lookup through ApisPerú.
- Book and reschedule appointments in available slots within approved shifts, with safeguards against double-booking.
- Export shifts and appointments to Excel and PDF. Patients can view their appointments using their DNI and date of birth and download their monthly calendar as a PDF.

## Tech stack

Java 21, Spring Boot, PostgreSQL, React, and Vite.

## Run locally

Install JDK 21, PostgreSQL 18 and its command-line tools, Python 3, Node.js 24, and pnpm 12.

1. If `server/.env` does not exist, copy [server/.env.example](server/.env.example) to `server/.env` and set the connection details. Follow the [database setup guide](db/README.md).
2. From `server`, start the backend with `.\mvnw.cmd spring-boot:run` on Windows or `sh ./mvnw spring-boot:run` on Linux and macOS.
3. In a separate terminal, go to `client` and run `pnpm install --frozen-lockfile` followed by `pnpm dev`.

Open [127.0.0.1:5173](http://127.0.0.1:5173). Vite forwards `/api` requests to the backend on port 8080. You can register a clinic from the home page or load the [sample data](db/README-demostracion.md).

## Tests

From `server`, run `.\mvnw.cmd verify` on Windows or `sh ./mvnw verify` on Linux and macOS. The [backend test guide](server/src/test/README.md) explains how to enable integration tests. From `client`, run `pnpm test` and `pnpm build`.

## Developer guides (in Spanish)

- [Backend and API](server/README.md)
- [Web client](client/README.md)
- [Maintenance and demo scripts](scripts/README.md)

[MIT License](LICENSE).

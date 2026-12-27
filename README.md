# Gauge Master Search

A React/Vite interface and Spring Boot API for searching the Bliss Aerospace gauge register. The backend reads the Excel workbook; the browser never opens the workbook directly.

## Requirements

- Java 17 or newer
- Maven 3.6+
- Node.js and npm
- The gauge Excel workbook (`.xlsx`) with worksheets containing an `ID NO` or `ID NUMBER` table header

## Configure the workbook

The backend defaults to the workbook you supplied:

`C:/Users/SNEHA T N/OneDrive/Desktop/gaugelist.xlsx`

Change `gauge.excel.path` in `backend/src/main/resources/application.properties`, or set `GAUGE_EXCEL_PATH` before starting Spring Boot. For example:

```powershell
$env:GAUGE_EXCEL_PATH = 'C:\GaugeData\GaugeMaster.xlsx'
```

The frontend loads worksheet names from `GET /api/gauges/sheets`, so added worksheets appear in the dropdown when the application loads. Use **Refresh list** to load worksheet changes without reloading the page. The `PLUG GUAGE` worksheet is the preferred default when present; `PLUG GAUGE` is also supported as its alternate spelling. Any selected worksheet can be searched, provided it has an `ID NO` or `ID NUMBER` header; description searches additionally require a Description of Instrument/Description header. Introductory rows above the table are supported. Each search reopens the workbook, so saved edits are read on the next request. The API returns the workbook file's last-modified time from its status endpoint; use it to confirm that the backend is reading the copy you just edited.

## Certificate PDFs

The API displays a **VIEW CERTIFICATE PDF** action when a `CERTIFICATES` column cell contains a PDF hyperlink, a PDF path, or a `HYPERLINK(...)` formula. Formula targets may be assembled from a quoted prefix, a cell reference, and a quoted suffix. HTTP(S) links open in a new browser tab. Relative local links such as `B1.pdf` resolve next to the workbook; PDFs in the configured certificate directory (default `C:\GaugeData\certificates`) are also supported. Local PDF paths are restricted to these configured workbook/certificate locations.

Set a different directory with `gauge.certificates.path` in `application.properties` or the `GAUGE_CERTIFICATES_PATH` environment variable. A certificate reference that is only a certificate number (not a PDF path or hyperlink) remains visible in the row, but cannot resolve a PDF until the workbook provides a PDF link/path; no file naming convention is assumed.

## Start the backend

From the project root:

```powershell
cd backend
mvn spring-boot:run
```

The API listens on `http://localhost:8081` (the port configured in `application.properties`). Example search:

```text
http://localhost:8081/api/gauges/search?type=RING%20GAUGE&id=B1
```

Search by ID number, instrument description, or both. Description searches are case-insensitive partial matches and can return multiple records; when both criteria are supplied, both must match.

```text
http://localhost:8081/api/gauges/search?type=RING%20GAUGE&description=thread
```

## Start the frontend

In another terminal:

```powershell
cd frontend
npm install
npm run dev
```

Open the Vite URL (normally `http://localhost:5173`). For local development, leave `VITE_API_BASE_URL` blank: the frontend sends `/api` requests to the same origin, and Vite proxies them to `http://localhost:8081`. This avoids browser CORS issues. Set `VITE_API_BASE_URL` only when using a separately hosted backend. Restart Vite after changing `.env` or `vite.config.js`.

The API permits GET requests from the Vite development origin `http://localhost:5173`.

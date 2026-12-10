## Postman tests

## Start Paperless

From the project folder, start REST for the basic tests.

```bash
docker compose up -d --build paperless-rest
```

For the full test, set `GEMINI_API_KEY` in your local `.env` using the same key as for Paperless. Start REST and both workers.

```bash
docker compose up -d --build paperless-rest ocr-worker genai-worker
```

## Run the tests

1. Import [Paperless.postman_collection.json](Paperless.postman_collection.json) in the Postman desktop app.
2. In Settings → General → Working directory, choose the project folder that contains `api-tests`.
3. Both Upload file and Upload duplicate PDF need [sample-document.pdf](sample-document.pdf). If the file is missing in Postman, select it under Body → form-data → file and save each request.
4. In the collection's Variables tab, choose `runProcessingChecks`.
   - `false` runs the basic API tests. It skips waiting for OCR and the summary. Expect 33 passing checks.
   - `true` also checks that the uploaded PDF can be found by its text and that its summary was saved. These checks may take a little longer. Expect 35 passing checks.
5. Click Run, select Functional → Local, and run one iteration. The collection uses the ID from the first upload and deletes the test PDF and tag at the end.

A `409` on Upload duplicate PDF and a `404` after deletion are expected. If an upload returns `415`, check the PDF attachment and the working directory. If the first upload returns `409`, check for a leftover test PDF from an earlier run.

## Run from the terminal or in CI

With REST running, run the 33 basic checks with the Postman CLI from the project folder:

```bash
postman collection run api-tests/Paperless.postman_collection.json
```

For all 35 checks, start REST and both workers as shown above, then run:

```bash
postman collection run api-tests/Paperless.postman_collection.json --env-var runProcessingChecks=true
```

This run calls Gemini using the key in your local `.env`.

GitHub Actions starts REST and waits for `GET /api/files` to respond before running the collection. It uses the default `runProcessingChecks=false` and expects 33 passing checks.

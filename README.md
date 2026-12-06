# ProofAs 

Live: https://proofas.karthiknarravula.dev/
#
ProofAs helps candidates find founders at startups with teams in India, write a short introduction, and track follow-ups. The sample directory contains 12 founders across six companies. Email is captured locally by Mailpit and can be read in ProofAs.

## Run on Windows, macOS, or Linux

| Operating system | Docker setup |
| --- | --- |
| Windows | Install [Docker Desktop for Windows](https://docs.docker.com/desktop/setup/install/windows-install/), start it in Linux containers mode, and use PowerShell or Windows Terminal. |
| macOS | Install [Docker Desktop for Mac](https://docs.docker.com/desktop/setup/install/mac-install/) for Apple silicon or Intel. Start it and use Terminal. |
| Linux | Start [Docker Desktop](https://docs.docker.com/desktop/setup/install/linux/) or [Docker Engine with the Compose plugin](https://docs.docker.com/compose/install/linux/) and use your terminal. |

Extract the ZIP and open a terminal in the extracted `ProofAs` folder that contains `compose.yaml`. Run the same commands on all three systems. The first build needs internet access.

```sh
docker compose version
docker compose up --build --wait
docker compose ps
```

Open [ProofAs](http://localhost:8080) and create a local account. Use a demo address such as `demo@example.test` and a password of at least 12 characters. The containers include Java, PostgreSQL, Mailpit, and Poppler for PDF import. Flyway creates the application tables and loads the startup directory. PostgreSQL is available on host port `5433`, and the optional Mailpit console is on [port 8025](http://localhost:8025).

When done, run `docker compose down`. The named volumes retain the database and captured emails.

If startup fails, run `docker compose logs --tail=60 app postgres mailpit`. If port 8080 is already in use, create a plain-text file named `.env` next to `compose.yaml`, add `PROOFAS_PORT=8081`, and rerun the startup command. Open [port 8081](http://localhost:8081).

## Walk through the sample

1. In **Profile**, click **Load sample**. The same fictional profile is available as a downloadable PDF for testing the import. Review the details and click **Save and find founders**.
2. In **Founders**, open a BrowserStack match and inspect the shared evidence and source links.
3. Click **Generate draft**, edit the message, and choose **Save draft** or **Send test**.
4. After sending, click **Open test preview**. The **Test inbox** displays the subject, recipient and text that Mailpit captured.
5. Open the record under **Outreach** to log a simulated reply or call booking.

All test messages use `preview@example.test`. The founder's name in a draft never affects the SMTP recipient. Accounts use unverified demo addresses and do not send signup or reset messages.

## Run Java locally

Install JDK 21 and Maven. Use Docker for the supporting services. For PDF import, install Poppler for your OS and add `pdftotext` to your PATH, or set `PROOFAS_PDF_COMMAND` to its full executable path.

```sh
docker compose up --wait postgres mailpit
mvn spring-boot:run
```

If you already run PostgreSQL natively, create a `proofas` database and give your app user ownership of it. Set the following environment variables in your shell or IDE run configuration before running Maven.

| Variable | Value |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://127.0.0.1:5432/proofas` for a server on port 5432 |
| `SPRING_DATASOURCE_USERNAME` | Your PostgreSQL app user |
| `SPRING_DATASOURCE_PASSWORD` | Your PostgreSQL app password |

Start a separate local Mailpit process with `mailpit --listen 127.0.0.1:8025 --smtp 127.0.0.1:1025`, or run `docker compose up --wait mailpit`. The optional MongoDB profile adapter is available for development with `PROOFAS_PROFILE_STORE=mongo`, `PROOFAS_MONGO_URI`, and `mvn -Pmongo spring-boot:run`.

## How it works

- Spring Boot serves the JavaScript interface and REST API. Account credentials use BCrypt and the server scopes profiles, drafts and message lookups to the signed-in account.
- PostgreSQL stores the profile, directory and outreach records. Flyway manages the schema. The [directory migration](src/main/resources/db/migration/V2__directory.sql) includes company and founder sources. Indian base refers to an operating location and can differ from global headquarters.
- Matching assigns 6 points for a shared school, 4/3 for a founder skill/interest and 2/1 for a startup skill/interest. Each topic scores once. Ties sort by name. The draft uses the strongest recorded match or starts with the company’s product focus.
- A database claim limits each founder to one test attempt per account. The mail carries an attempt-specific Message-ID. ProofAs checks the signed-in account’s attempt before querying Mailpit and displays the result as plain text. An uncertain attempt stays available for inspection and does not automatically send again.
- Demo accounts and the optional Mailpit console are intended for local use. A hosted version would need HTTPS, login rate limiting, account recovery, and a private Mailpit instance.

## Verify

Run `mvn test` for matching, API validation, account and workspace boundaries, and the Mailpit preview contract. With the stack up, run `py -3 scripts/smoke.py` on Windows or `python3 scripts/smoke.py` on macOS or Linux. It tests PDF import, ranking, concurrent sends, the captured message, account isolation and a saved follow-up. If you changed the app port, set `PROOFAS_URL` to the matching URL before running the script.

## Submission note

ProofAs seeds six companies and 12 founders from first-party leadership, product and company pages. The proposed founder-email workflow starts with published professional addresses and company domains, checks syntax and MX, then verifies candidate mailboxes where permitted. Catch-all and unknown results are kept out of the verified set. The demo sends only to local Mailpit.

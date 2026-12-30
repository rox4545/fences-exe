# FENCES.EXE — Slitherlink solver, Java backend

## Run
Needs a JDK, version 11 or newer (`javac -version`).

- Windows: double-click `run.bat`
- Mac / Linux: `sh run.sh`

Then open http://localhost:8080. Opening `web/index.html` directly will not solve, because the solvers run in Java.
No external libraries are used.

## Backend (Java, `src/`)
| File | Role |
|---|---|
| `Board.java` | graph of dots and edges, union-find |
| `Engine.java` | rules, propagation, conflict sets, lower bounds, MRV, trace |
| `Solver.java` | common interface |
| `BT1.java` `BT2.java` `BB1.java` `BB2.java` | the four algorithms |
| `BT1Debug.java` | line-by-line recording for the debugger page |
| `Server.java` | built-in Java web server (`/api/solve`, `/api/debug`) |
| `Json.java` | small JSON reader and writer |

## Frontend (`web/`)
HTML, CSS and JavaScript for the screen only: drawing the board, User Mode (including its live
rule checks in `js/board.js`), trace playback and charts. No solving algorithm runs in the browser.

BT-2 keeps conflict sets in `BigInteger`, and B&B-2 uses `java.util.PriorityQueue`.

## Public link
Push this folder to GitHub and create a Web Service on Render from it (it uses the `Dockerfile`).

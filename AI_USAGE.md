# AI Usage

## Agent setup

Claude Code and Codex ran in T3 Code with shell, file, Git and Docker access. Claude Code ran each task in
its own session, with the second review independent of the first review’s fixes. Codex used GPT-6.2 Sol with
high reasoning effort for the final review and follow-up. No subagents.

## How I worked

The agents wrote and ran the code. The engineering decisions were mine:

- **Requirements.** I read the brief and the reference code, found what the brief leaves open and decided each gap,
  including why repeated calls of a monthly calculator must never credit twice. Every decision is in [ASSUMPTIONS.md](ASSUMPTIONS.md).
- **Safety net first.** The reference results were pinned with literal values at every plan boundary before the
  calculator was touched.
- **Quality bar.** I set the non-negotiables: `BigDecimal` for all money, every error as JSON with the service's
  own codes, interest rules extensible without touching the calculator, least-privilege database users, and
  performance measured under load.
- **Review.** I had the solution reviewed as a strict reviewer would and decided which findings to fix and which
  decisions stand.
- **Scope and design.** I kept the scope to the brief, two endpoints and nothing scheduled, and chose the package
  layout.

## Models

| Model | Work |
|-------|------|
| Claude Opus 5.5 | Implementation, the first review and its fixes, documentation |
| Claude Sonnet 5.5 | The second review and its fixes, the CI fix, the package layout |
| Claude Fable 5.2 | Part of the second review |
| GPT-6.2 Sol | Final review and documentation fixes; API, Swagger, launcher, fixtures, Java packages, CI and release |

## Cost

A Claude Team premium seat covered the Claude work with no extra per-token charges. All dollar amounts
below are **API-equivalent estimates**, not invoiced charges or subscription fees.

Public standard rates at the time of this snapshot (USD per million tokens):

| Model | Ordinary input | Cache write | Cache read | Output |
|---|---:|---:|---:|---:|
| [Claude Opus 5.5](https://platform.claude.com/docs/en/about-claude/pricing#model-pricing) | $4.00 | $8.00 (1h) | $0.20 | $20.00 |
| Claude Sonnet 5.5 | $2.00 | $4.00 (1h) | $0.10 | $10.00 |
| Claude Fable 5.2 | $8.00 | $16.00 (1h) | $0.20 | $40.00 |
| [GPT-6.2 Sol](https://developers.openai.com/api/docs/models/gpt-6.2-sol#pricing) | $2.00 | $2.50 (30m) / $5.00 (12h) | $0.10 | $10.00 |

Cache reads are reused input tokens. All recorded Claude cache writes used one-hour retention. The Codex
logs report `cache_write_input_tokens: 0` for all 253 Sol requests in this snapshot, despite recording
cache reads. They do not establish how many tokens were written or for how long. Sol cache writes are
therefore shown as **not measured**, not as a confirmed zero. Sol's “Other input” includes all non-read
input; the estimates price it at the ordinary input rate and omit any separate cache-write premium. The
cache-write total includes only the measured Claude writes.

No logged Sol request crossed the long-context threshold. Sol output includes reasoning tokens.
Cost totals are calculated before rounding to cents.

A **turn** is one user message in the seven T3 Code project threads, including replies sent during an
active run. A **request** here has a provider usage record: one per distinct Claude message ID or Codex
response ID. One turn can produce multiple requests. Unlogged retries and T3 housekeeping are not counted.

Claude Code usage is complete through 2026-12-09 19:11:27 UTC. Codex usage is recorded through
2026-12-10 13:06:39.616 UTC. The final phase is a snapshot of the active release
and disclosure turn; requests after the cutoff are not included.

### Usage by model

| Model | Requests | Other input | Measured cache writes | Cache reads | Output | Total tokens | Est. API cost |
|---|---:|---:|---:|---:|---:|---:|---:|
| Claude Opus 5.5 | 1,191 | 2,398 | 2,778,183 | 221,554,590 | 1,253,615 | 225,588,786 | $91.62 |
| Claude Sonnet 5.5 | 124 | 248 | 403,501 | 17,973,078 | 111,252 | 18,488,079 | $4.52 |
| Claude Fable 5.2 | 22 | 44 | 198,771 | 3,046,829 | 55,873 | 3,301,517 | $6.02 |
| GPT-6.2 Sol | 253 | 523,987 | Not measured | 20,594,432 | 131,749 | 21,250,168 | $4.42 |
| **Total** | 1,590 | 526,677 | 3,380,455 | 263,168,929 | 1,552,489 | 268,628,550 | $106.59 |

### Usage by phase

| Phase | Models | Turns | Requests | Output | Total tokens | Est. API cost |
|---|---|---:|---:|---:|---:|---:|
| Implementation | Opus 5.5 | 14 | 513 | 582,633 | 97,338,739 | $38.73 |
| First review and its fixes | Opus 5.5 | 3 | 339 | 381,522 | 65,107,256 | $26.40 |
| Second, independent review and its fixes | Sonnet 5.5, Fable 5.2 | 2 | 69 | 110,169 | 13,997,623 | $8.50 |
| CI fix | Sonnet 5.5 | 3 | 20 | 16,527 | 1,536,738 | $0.55 |
| Package layout and scope | Sonnet 5.5 | 9 | 57 | 40,429 | 6,255,235 | $1.50 |
| Documentation and release | Opus 5.5 | 15 | 339 | 289,460 | 63,142,791 | $26.48 |
| Final review and documentation fixes | GPT-6.2 Sol | 3 | 40 | 26,591 | 2,925,573 | $0.79 |
| API and documentation fixes | GPT-6.2 Sol | 3 | 63 | 29,896 | 5,288,827 | $1.11 |
| Usage disclosure, release assets and CI | GPT-6.2 Sol | 4 | 22 | 5,412 | 2,390,604 | $0.32 |
| Swagger examples and JSON seeding | GPT-6.2 Sol | 1 | 14 | 10,479 | 1,800,727 | $0.32 |
| Usage audit, loopback and seed profiles | GPT-6.2 Sol | 1 | 36 | 26,550 | 2,591,864 | $0.68 |
| Assumption links and cache reporting | GPT-6.2 Sol | 1 | 12 | 6,920 | 1,329,968 | $0.27 |
| Repository visibility and branch cleanup | GPT-6.2 Sol | 2 | 9 | 2,469 | 1,146,594 | $0.15 |
| Database and service package layout | GPT-6.2 Sol | 1 | 20 | 12,882 | 1,162,442 | $0.35 |
| Java CI fix, release and usage update | GPT-6.2 Sol | 3 | 37 | 10,550 | 2,613,569 | $0.44 |
| **Total** |  | 65 | 1,590 | 1,552,489 | 268,628,550 | $106.59 |

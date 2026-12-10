# AI Usage

## Agent setup

Claude Code in the T3 Code harness, with shell, file, Git and Docker access to this repository. Each task ran as
one agent in its own session; the second review ran in a separate session alongside the first review's fixes, so it
was not anchored on them. No sub-agents.

## How I worked

The agent wrote and ran the code. The engineering decisions were mine:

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

## Cost

A Claude Team premium seat at a flat monthly fee covered the Claude work. No extra usage was billed, so there was no
per-token spend. Token counts are from the Claude Code session logs, up to 2026-12-09 18:44 UTC:

| Model | Requests | Input | Cache writes | Cache reads | Output | Total |
|-------|---------:|------:|-------------:|------------:|-------:|------:|
| Claude Opus 5.5 | 1,179 | 2,374 | 2,769,955 | 220,041,586 | 1,250,109 | 224,064,024 |
| Claude Sonnet 5.5 | 124 | 248 | 403,501 | 17,973,078 | 111,252 | 18,488,079 |
| Claude Fable 5.2 | 22 | 44 | 198,771 | 3,046,829 | 55,873 | 3,301,517 |
| **All** | **1,325** | **2,666** | **3,372,227** | **241,061,493** | **1,417,234** | **245,853,620** |

Cache reads are the conversation context re-read on every request; they make up
98 % of the total.

A turn is one prompt I typed; the agent's requests per turn are its tool calls and replies.

| Phase | Models | Turns | Requests | Output | Total |
|-------|--------|------:|---------:|-------:|------:|
| Implementation | Opus 5.5 | 14 | 513 | 582,633 | 97,338,739 |
| First review and its fixes | Opus 5.5 | 3 | 339 | 381,522 | 65,107,256 |
| Second, independent review and its fixes | Sonnet 5.5, Fable 5.2 | 2 | 69 | 110,169 | 13,997,623 |
| CI fix | Sonnet 5.5 | 3 | 20 | 16,527 | 1,536,738 |
| Package layout and scope | Sonnet 5.5 | 9 | 57 | 40,429 | 6,255,235 |
| Documentation and release | Opus 5.5 | 15 | 327 | 285,954 | 61,618,029 |
| **All** | | **46** | **1,325** | **1,417,234** | **245,853,620** |

## Final review + documentation fixes

- **Setup and model:** one Codex session in T3 Code, GPT-6.2-Sol with high reasoning effort; no subagents.
- **Work:** compared the submission with the original brief, traced the code and tests, checked both HTTP
  operations against local PostgreSQL, and clarified the docs. No application behavior changed.
- **Cost:** about **$0.79** for the final review + documentation fixes, estimated at the
  [standard GPT-6.2 Sol API rates](https://developers.openai.com/api/docs/models/gpt-6.2-sol):
  $2 per million uncached input tokens, $0.10 per million cached input tokens and $10 per million output tokens.
  The Codex session recorded 121,254 uncached input, 2,777,728 cached input and 26,591 output tokens
  (including reasoning) through 2026-12-10 10:16 UTC.
- **Follow-up:** removed the deposit filter, improved balance-update results and documented the error codes.
  The same session's cumulative usage through 10:34 UTC was 243,876 uncached input, 5,478,912 cached input
  and 42,748 output tokens, or about **$1.46**, including the initial review. These are API-price estimates,
  not charges from an invoice, and are separate from the Claude totals.

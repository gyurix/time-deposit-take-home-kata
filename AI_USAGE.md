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
| GPT-6.2 Sol | Final review and documentation fixes; deposit retrieval, balance-update results and Swagger error codes |

## Cost

A Claude Team premium seat covered the Claude work with no extra per-token charges. Sol costs are estimates,
not invoiced charges. The [standard GPT-6.2 Sol API rates](https://developers.openai.com/api/docs/models/gpt-6.2-sol) are
$2 per million uncached input tokens, $0.10 per million cached input tokens and $10 per million output tokens.

Token counts come from session logs: Claude Code through 2026-12-09 18:44 UTC; Codex through
2026-12-10 10:34 UTC. A dash means not recorded or not applicable.

| Model | Requests | Uncached input | Cache writes | Cache reads | Output | Total | Est. API cost |
|-------|---------:|------:|-------------:|------------:|-------:|------:|--------------:|
| Claude Opus 5.5 | 1,179 | 2,374 | 2,769,955 | 220,041,586 | 1,250,109 | 224,064,024 | — |
| Claude Sonnet 5.5 | 124 | 248 | 403,501 | 17,973,078 | 111,252 | 18,488,079 | — |
| Claude Fable 5.2 | 22 | 44 | 198,771 | 3,046,829 | 55,873 | 3,301,517 | — |
| **Claude subtotal** | **1,325** | **2,666** | **3,372,227** | **241,061,493** | **1,417,234** | **245,853,620** | — |
| GPT-6.2 Sol | — | 243,876 | — | 5,478,912 | 42,748 | 5,765,536 | $1.46 |

Cache reads count previously processed input reused from cache. Sol output includes reasoning tokens.
Cost totals are calculated before rounding.

A turn is one prompt I typed. Claude Code may make multiple model requests per turn.

| Phase | Models | Turns | Requests | Output | Total | Est. API cost |
|-------|--------|------:|---------:|-------:|------:|--------------:|
| Implementation | Opus 5.5 | 14 | 513 | 582,633 | 97,338,739 | — |
| First review and its fixes | Opus 5.5 | 3 | 339 | 381,522 | 65,107,256 | — |
| Second, independent review and its fixes | Sonnet 5.5, Fable 5.2 | 2 | 69 | 110,169 | 13,997,623 | — |
| CI fix | Sonnet 5.5 | 3 | 20 | 16,527 | 1,536,738 | — |
| Package layout and scope | Sonnet 5.5 | 9 | 57 | 40,429 | 6,255,235 | — |
| Documentation and release | Opus 5.5 | 15 | 327 | 285,954 | 61,618,029 | — |
| **Claude subtotal** | | **46** | **1,325** | **1,417,234** | **245,853,620** | — |
| Final review and documentation fixes | GPT-6.2 Sol | — | — | 26,591 | 2,925,573 | $0.79 |
| Follow-up API and documentation fixes | GPT-6.2 Sol | — | — | 16,157 | 2,839,963 | $0.68 |

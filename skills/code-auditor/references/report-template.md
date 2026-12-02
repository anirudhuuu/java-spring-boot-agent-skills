# Report template

Keep it scannable. Fill every section; write "None found" rather than dropping a section.

```markdown
# Code audit: <project name>

**Maturity: L<n> <name> (<total>/100)** · Java <version> · <build tool> · <main LOC> main / <test LOC> test LOC
Scope: <what was scanned and what was read by hand> · Confidence: <high | medium | low>

## Summary
<2-3 sentences: overall state and the single most important thing to do next.>

## Scores
| Dimension | Score | Key evidence |
|---|---|---|
| Design and structure | x/5 | <one line with numbers> |
| Code quality and idioms | x/5 | |
| Error handling and robustness | x/5 | |
| Testing | x/5 | |
| Build, tooling and hygiene | x/5 | |

## Top fixes (highest impact first)
1. **<Title>** - `path/File.java:123`
   Problem: <what is wrong>. Impact: <why it matters>. Fix: <concrete change>. Effort: <S | M | L>.
2. ...

(5-10 items. Group repeated issues into one item with several locations.)

## Strengths
- <What is done well and should be kept.>

## Path to the next level
<3-5 steps that would move the codebase up one maturity level, in order.>
```

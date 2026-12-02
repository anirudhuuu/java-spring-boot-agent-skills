# Architecture review checklist

Read the code, configs and any existing docs first. For each item, answer with evidence (file, diagram, metric) and rate the risk: **high** (likely to hurt within months), **medium**, **low**.

## Fit for purpose
- Are the top quality scenarios written down with numbers? Does the design meet them, and is there evidence (load test, metrics)?
- Is anything clearly over-built for the actual load (services, caches, queues nobody needs)?

## Structure
- Do module/service boundaries follow business capabilities? Do most changes stay inside one?
- Is there a single owner for each piece of data? Any shared database between deployables?
- Are dependencies one-directional (no cycles between modules)? Is that enforced by a test?

## Data
- Is the data model sound for the main queries (indexes, no unbounded growth without retention)?
- How are schema changes deployed without downtime?
- Backups: tested restores, RPO/RTO defined?

## Integration
- Every remote call: timeout, retry policy, failure behaviour?
- Messaging: idempotent consumers, dead-letter handling, schema versioning?
- Public APIs: versioning and deprecation policy?

## Operations
- Can you trace one request across components? Are there SLOs and alerts tied to them?
- Deploys: automated, repeatable, with rollback? Same artefact in every environment?
- Runbooks for the top failure modes?

## Security
- Authentication and authorisation at every entry point, including internal calls?
- Secrets management, least-privilege access to data stores and cloud resources?
- Sensitive data identified, encrypted, and kept out of logs?

## Team and cost
- Does the architecture match team size? (One team running ten services is a warning sign.)
- Monthly cost known and acceptable? Largest cost drivers identified?

## Output
Summarise as: top 3 risks with evidence and recommended action, decisions worth recording as ADRs, and what's working well.

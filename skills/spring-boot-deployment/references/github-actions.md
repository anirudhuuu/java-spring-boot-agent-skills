# GitHub Actions

Check for newer major versions of each action when you copy these, and let Dependabot keep them updated (see the end of this file).

## Contents

- [CI: build and test every push and PR](#ci-build-and-test-every-push-and-pr)
- [Publish the image (main only)](#publish-the-image-main-only)
- [Deploy](#deploy)
- [Security](#security)
- [Keep it updated](#keep-it-updated)
- [Common extras](#common-extras)

## CI: build and test every push and PR

```yaml
# .github/workflows/ci.yml
name: ci
on:
  push:
    branches: [main]
  pull_request:

permissions:
  contents: read

concurrency:
  group: ${{ github.workflow }}-${{ github.ref }}
  cancel-in-progress: ${{ github.event_name == 'pull_request' }}

jobs:
  verify:
    runs-on: ubuntu-latest
    timeout-minutes: 20
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: 21
          cache: maven
      - run: ./mvnw -B -ntp verify
      - if: failure()
        uses: actions/upload-artifact@v7
        with:
          name: test-reports
          path: |
            **/target/surefire-reports/
            **/target/failsafe-reports/
          retention-days: 7
```

- `ubuntu-latest` runners have Docker, so Testcontainers tests run as-is.
- `cache: maven` caches `~/.m2/repository` keyed on the pom files. For Gradle use `cache: gradle` or `gradle/actions/setup-gradle`.
- `-B -ntp`: batch mode, no download progress noise in logs.
- Cancel superseded PR runs (`concurrency`), never cancel runs on `main`.
- Make `verify` a required status check in branch protection.

## Publish the image (main only)

```yaml
  image:
    needs: verify
    if: github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    permissions:
      contents: read
      packages: write
    steps:
      - uses: actions/checkout@v7
      - uses: docker/setup-buildx-action@v4
      - uses: docker/login-action@v4
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}
      - id: meta
        uses: docker/metadata-action@v6
        with:
          images: ghcr.io/${{ github.repository }}
          tags: type=sha,format=long
      - uses: docker/build-push-action@v7
        with:
          context: .
          push: true
          tags: ${{ steps.meta.outputs.tags }}
          labels: ${{ steps.meta.outputs.labels }}
          cache-from: type=gha
          cache-to: type=gha,mode=max
```

- Tag by commit SHA; promote the same tag through environments.
- `type=gha` stores BuildKit layer cache in the Actions cache, so unchanged dependency layers aren't rebuilt.
- For AWS ECR instead of GHCR, see the `spring-boot-on-aws` skill (OIDC role + `aws-actions/amazon-ecr-login`).

## Deploy

```yaml
  deploy-staging:
    needs: image
    runs-on: ubuntu-latest
    environment: staging          # protection rules, environment secrets
    steps:
      - run: echo "deploy ghcr.io/${{ github.repository }}:sha-${{ github.sha }}"
```

- Use GitHub **environments** for per-environment secrets and required reviewers before production.
- With GitOps (Argo CD, Flux), the deploy step only bumps the image tag in the config repo.
- Keep rollback as "deploy the previous SHA" with the same workflow (`workflow_dispatch` with a `sha` input).

## Security

- Default `permissions: contents: read` at the top; grant more per job.
- Use OIDC (`id-token: write`) to get short-lived cloud credentials; no access keys in secrets.
- Pin third-party actions to a full commit SHA (`uses: owner/action@<sha> # v1.2.3`); GitHub's own `actions/*` by major tag is a common compromise.
- `pull_request` from forks gets no secrets; never use `pull_request_target` to build untrusted code.
- Don't echo secrets; GitHub masks known ones, but not values derived from them.

## Keep it updated

```yaml
# .github/dependabot.yml
version: 2
updates:
  - package-ecosystem: maven
    directory: /
    schedule: { interval: weekly }
    groups:
      spring: { patterns: ["org.springframework*"] }
  - package-ecosystem: github-actions
    directory: /
    schedule: { interval: weekly }
  - package-ecosystem: docker
    directory: /
    schedule: { interval: weekly }
```

## Common extras

- Dependency and CVE scanning: GitHub dependency review on PRs, CodeQL for Java (`github/codeql-action`), Trivy on the built image.
- Mutation testing on a schedule or on changed packages (see `test-strategist`), not on every PR of a large codebase.
- Lint workflows with `actionlint` and manifests with `kubeconform` in the same CI run.

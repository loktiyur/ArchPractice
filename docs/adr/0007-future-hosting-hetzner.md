# 0007: Future backend hosting on a small Hetzner Cloud VPS

- **Status**: Accepted. Applies when the backend leaves the desktop app ([ADR 0004](0004-backend-runs-locally-first.md)).
- **Date**: 2026-12-20

## Context
Once the local backend works well, it moves to a small host that is cheap, with a reasonable price for what it offers. Options compared in December 2026 (prices from third-party sources; check the provider's own pricing page before buying):

| Option | Price | Assessment |
|---|---|---|
| Hetzner Cloud small VPS (2 vCPU, 4 GB RAM) | about €3.30–4.50/month | Best value. Backend and database run in Docker on one server. No cold starts. Server maintenance and backups (about +20%) are ours. |
| Google Cloud Run | free tier, then pay-per-use | Needs a card. Java starts slowly after scaling to zero. A managed database costs extra. |
| Render | free tier | Sleeps after 15 minutes. 512 MB RAM is tight for Java. |
| Fly.io | free terms unclear (late 2026) | Smallest machines are too small for Java. |

## Decision
Host the backend on a **small Hetzner Cloud VPS** using Docker, with the database on the same server. Pick the exact server size, region, backup plan and database setup when the move happens.

## Consequences
- The backend must build into a container image. CD gets a deploy job for staging and production.
- Server maintenance becomes our job: OS updates, TLS, backups and monitoring. Plan that work in the hosting milestone.

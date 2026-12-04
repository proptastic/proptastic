- **The docs site deploys to Cloudflare Pages.** `.github/workflows/docs.yml` deploys main and
  each pull request that changes the docs to a preview, and a run by hand to docs.proptastic.io;
  until its two secrets are set, it builds the site, skips the deploy with a notice, and passes.

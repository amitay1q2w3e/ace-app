# CI template hole

`web-private-tests.yml` is a ready GitHub Actions workflow (Python
unit tests, `bash -n` on deploy scripts, Terraform fmt/validate),
kept here as a template because the Muse GitHub App may lack the
`workflows` permission to create files under `.github/workflows/`
— pushing it there could fail or be rejected.

To activate (Amitay or Code, one copy):

```bash
mkdir -p .github/workflows
cp web-private/deploy/ci/web-private-tests.yml .github/workflows/
```

Then commit on a branch/PR as usual. Until then, run locally:

```bash
cd web-private
python3 -m unittest discover -s tests -v
bash -n deploy/install-vm.sh deploy/install-oracle.sh deploy/configure.sh
```

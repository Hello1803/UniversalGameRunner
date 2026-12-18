# Put this project on GitHub

This directory is a source snapshot, not an already-connected Git repository.
Create a new private repository (recommended for a personal/friends project)
on your GitHub account. Do not initialize the remote with a README, .gitignore
or license, because those files are managed locally. A GitHub account and
permission to push to your repository are required.

Extract the supplied archive, open the directory containing README.md in
PowerShell, then:

```powershell
git init
git branch -M main
git add .
git update-index --chmod=+x gradlew
git status --short
git commit -m "Initial working Universal Game Runner v0.7.0"
```

Review staged files before committing. No local.properties, debug/release
keystores, credential files, personal saves or generated APKs should be staged.
Do not add private invite strings, wireless ADB codes or access tokens.
The example game ZIPs, SDK and Gradle wrapper JAR are intentionally included.

Add the repository URL copied from GitHub (replace YOUR_USERNAME):

```powershell
git remote add origin https://github.com/YOUR_USERNAME/UniversalGameRunner.git
git remote -v
git push -u origin main
```

If Git asks you to authenticate, use your normal GitHub sign-in/credential
manager. Do not put tokens into the repository URL or source files. If you
already have a local Git repository, inspect git status and git remote -v
instead of reinitializing or overwriting its origin. Never force-push to a
remote with work you want to preserve.

Optional: mark this working snapshot after the first commit:

```powershell
git tag -a v0.7.0 -m "Working offline-first snapshot"
git push origin v0.7.0
```

GitHub's official guide: [Adding locally hosted code](https://docs.github.com/en/migrations/importing-source-code/using-the-command-line-to-import-source-code/adding-locally-hosted-code-to-github).

There is no public app release required. Keep the generated APK local and
share it directly with your friends. No project-wide license is assigned
by this packaging; choose one if you intentionally decide to make your project
public. See the included third-party notices.

A release is a tag. GitHub builds the app, and the version comes from the tag.

```sh
git tag v1.2.3 && git push origin v1.2.3
```

Or on the website: *Releases, Draft a new release*, type the new tag, choose `main`, and publish.

[`apk.yaml`](https://github.com/RayvenClaw/pylon/blob/main/.github/workflows/apk.yaml) runs the checks, builds and signs `pylon-v1.2.3.apk`, and attaches it to the release, with its `.sha256`.

## Before

* `sh scripts/check.sh` passes.
* The tag must be like `v1.2.3`, and the version higher than the last one: Android installs an update only then.
* *Actions, apk, Run workflow* tries the build without releasing; that APK is not signed.

## Secrets

The workflow needs two secrets of the repository (*Settings, Secrets and variables, Actions*):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | `base64 -w0 ~/pylon-key/pylon.p12` |
| `ANDROID_KEYSTORE_PASSWORD` | `cat ~/pylon-key/password` |

Without them, or with another key than the one `CERTIFICATE` in the workflow names, it stops before it builds.

> **Caution:** The signing key cannot be replaced. If it is lost, nobody can update the app any more without removing it first. Keep a copy outside of the computer, and never commit it.

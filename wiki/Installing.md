All versions are on the [releases page](https://github.com/RayvenClaw/pylon/releases). The [newest one](https://github.com/RayvenClaw/pylon/releases/latest) is usually the right one.

You need Android 10 or newer.

1. Download `pylon-v….apk` from the newest release, on the phone or on a computer from which you copy it over.
2. Open the file on the phone. Android asks once whether the app you opened it with may install apps.
3. Open Pylon.

## Updating

Install the newer APK over the old one. Your servers stay. Android accepts an update only if it is signed with the same key as the app that is there, and all releases are.

## Checking a download

Next to each file is one that ends in `.sha256`. With both in the same folder:

```sh
sha256sum -c pylon-v1.2.0.apk.sha256
```

An APK can also be checked for who signed it. `apksigner verify --print-certs` must show this SHA-256 digest:

```
cc19d13dbf3241ada95194758a522fa8a892d7518fcd77edb1b3093a36764720
```

Next: [Adding a server](Adding-a-server)

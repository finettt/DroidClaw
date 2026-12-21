# PRoot Runtime — Third-Party Notice

DroidClaw bundles pinned copies of the Termux PRoot runtime in
`app/src/main/jniLibs/` (architectures `arm64-v8a` and `x86_64`) to provide a
rootless Linux user-space sandbox. The binaries are not built from source in
this repository; the pinned Termux package archives are vendored under
`vendor/proot/`, extracted at build time, SHA-256 verified, and embedded in
the APK.

This document satisfies the attribution and corresponding-source offer
requirements of the licenses covering these components (GPL-2.0-or-later for
PRoot; LGPL-3.0 for libtalloc; BSD-3-Clause for libandroid-shmem).

## Components

| File (per architecture) | Package | Version | License |
|---|---|---|---|
| `libproot.so` | proot | 5.1.107.104 | GPL-2.0-or-later |
| `libproot-loader.so` | proot | 5.1.107.104 | GPL-2.0-or-later |
| `libproot-loader32.so` | proot | 5.1.107.104 | GPL-2.0-or-later |
| `libtalloc.so` | libtalloc | 2.6.0 | LGPL-3.0 |
| `libandroid-shmem.so` | libandroid-shmem | 0.7 | BSD-3-Clause |

## Provenance

- **proot** — homepage <https://proot.me/>, source <https://gitlab.com/Thijs/proot>
  (mirrored at <https://github.com/termux/proot>). Copyright STMicroelectronics.
- **libtalloc** — Samba talloc memory allocator, source tarball from
  <https://download.samba.org/pub/talloc/talloc-2.6.0.tar.gz>
  (maintained under the Samba project, <https://www.samba.org/>). Copyright
  Andrew Tridgell et al., the Samba team.
- **libandroid-shmem** — shared-memory helper for Android, source
  <https://github.com/termux/libandroid-shmem>. Copyright Sergii Pylypenko
  and Fredrik Fornwall.

They are distributed as Termux packages built for Android (aarch64 and
x86_64). The pinned archives are vendored under `vendor/proot/`; if a vendor
file is missing, the fetch script downloads it from the Termux package
repository mirrors:

- Primary: `https://packages.termux.dev/apt/termux-main`
- Mirror: `https://grimler.se/termux/termux-main`

## Modification notice

The bundled PRoot binary is modified after extraction: its `DT_NEEDED`
entry is rewritten from `libtalloc.so.2` to `libtalloc.so` so the unversioned
jniLibs name resolves on Android. This is an object-level relocation-name
change only; no PRoot code is modified. The modification is performed by
`scripts/fetch-proot-binaries.py`.

libtalloc and libandroid-shmem are bundled unmodified.

## Pinning and integrity

The exact archive and its SHA-256 are pinned in `scripts/fetch-proot-binaries.py`:

| Package | Version | Architecture | Archive | SHA-256 |
|---|---|---|---|---|
| proot | 5.1.107.104 | aarch64 | `pool/main/p/proot/proot_5.1.107.104_aarch64.deb` | `deecd14c8f2e05f2235d9edddc211ba288033091e10dbc06c0619a5af6f064db` |
| proot | 5.1.107.104 | x86_64 | `pool/main/p/proot/proot_5.1.107.104_x86_64.deb` | `4d921259207f8eb12e454771de21591427233a8a06cdd1352a33673d658d0eef` |
| libtalloc | 2.6.0 | aarch64 | `pool/main/libt/libtalloc/libtalloc_2.6.0_aarch64.deb` | `9e1a28ccd53d96cf3f45ee51275f006f642cada4ee551dc38a1a96d4978d753d` |
| libtalloc | 2.6.0 | x86_64 | `pool/main/libt/libtalloc/libtalloc_2.6.0_x86_64.deb` | `55769ac31bb6ff4ac4ef3df9e12d4d78a48ac788047d3b45581bdcf577c93fff` |
| libandroid-shmem | 0.7 | aarch64 | `pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb` | `0da3a24d558b93c92bcf8d611e0826a99ff96e396b148e6cdf33b47c47c57ff6` |
| libandroid-shmem | 0.7 | x86_64 | `pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_x86_64.deb` | `ffa9e4c87467b158b148d0ff92dda796aa038276c2075af3269cdcdb06f25797` |

The resulting installed binaries are additionally recorded (with their final
SHA-256 after the DT_NEEDED rewrite) in `app/src/main/jniLibs/.proot-runtime.json`,
so a tampered or drifted copy is rejected at build time.

## Corresponding source

You have the right to receive the complete corresponding source code for
these components, including the modification described above (a one-line
`DT_NEEDED` string rewrite, see `scripts/fetch-proot-binaries.py`). Obtain it
from:

- proot 5.1.107.104: <https://gitlab.com/Thijs/proot> (mirrored at
  <https://github.com/termux/proot>)
- libtalloc 2.6.0: <https://download.samba.org/pub/talloc/talloc-2.6.0.tar.gz>
- libandroid-shmem 0.7: <https://github.com/termux/libandroid-shmem>

The fetch script in this repository (`scripts/fetch-proot-binaries.py`) is
itself part of the corresponding source describing how the distributed
binaries are produced.

## Licenses

- **proot** — GNU General Public License, version 2 or (at your option) any
  later version — <https://www.gnu.org/licenses/old-licenses/gpl-2.0.html>.
  PRoot carries no additional linking exception.
- **libtalloc** — GNU Lesser General Public License, version 3 or later
  (per the `LICENSE` file in the 2.6.0 release tarball) —
  <https://www.gnu.org/licenses/lgpl-3.0.html>. Users may replace or update
  `libtalloc.so` with a compatible version without modifying this project.
- **libandroid-shmem** — BSD 3-Clause "New" or "Revised" License (per the
  `LICENSE` file in the upstream repository) —
  <https://opensource.org/licenses/BSD-3-Clause>.

## Relationship to DroidClaw

`libproot.so` is loaded by `ProotRuntime` as an external runtime whose
processes are traced via ptrace; it is not statically linked into the
application. The GPL/LGPL/BSD components are shipped as plain shared objects
under `jniLibs/` and can be obtained or replaced independently. DroidClaw's
own code remains under its own license; nothing in this repository claims to
be part of the PRoot, talloc, or libandroid-shmem works.

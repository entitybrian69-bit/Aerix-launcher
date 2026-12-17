# Installing Aerix Launcher on Windows, and what the warnings mean

Aerix Launcher for Windows is not code-signed yet, and it has not been downloaded enough times for
SmartScreen to know it. That produces two warnings on a fresh machine. Neither is a virus detection,
and this page explains what each one actually says, how to check the file yourself, and what to do.

If anything here does not match what you see, **do not run the file** — open an issue instead.

---

## Which file to download

From the release page for `desktop-2.4.4`
(<https://github.com/luciferstudios/Aerix-launcherPc/releases/tag/desktop-2.4.4>):

| File | Use it if |
|---|---|
| `AerixLauncher-2.4.4-windows-portable.zip` | **Recommended.** Unzip anywhere and run `AerixLauncher.exe`. Ships its own Java runtime, so no separate Java install is needed, and it writes nothing outside your own folders. |
| `AerixLauncher-2.4.4.exe` | You want Start Menu and desktop shortcuts and an entry in Add/Remove Programs. This is a normal Windows installer. |
| `AerixLauncher-2.4.4-portable.zip` | Only if you already have Java 17 or newer installed and would rather not download a runtime. |

The portable ZIP is the recommended download because it is the most transparent thing we ship: a real
`AerixLauncher.exe` sitting next to the runtime it uses, with no self-extraction step.

---

## Step 1 — check the file before you run it

Every release publishes `SHA256SUMS.txt`. Compare it with the file you downloaded. In PowerShell:

```powershell
Get-FileHash .\AerixLauncher-2.4.4-windows-portable.zip -Algorithm SHA256
```

or without PowerShell:

```
certutil -hashfile AerixLauncher-2.4.4-windows-portable.zip SHA256
```

The value must match the line in `SHA256SUMS.txt` **exactly**. If it does not, the download was
damaged or tampered with — delete it and download again from the release page. Never continue past a
hash mismatch, no matter what any dialog says.

## Step 2 — if Windows says "Windows protected your PC"

You will see a blue box: *"Microsoft Defender SmartScreen prevented an unrecognized app from
starting."* This is not a malware detection. It means SmartScreen has no reputation record for the
file, which is what happens to every unsigned file that few people have downloaded yet.

To proceed:

1. Click **More info**.
2. Check the publisher line. It will say **Unknown publisher**, because the build is unsigned. That
   is expected here and is not itself a bad sign, but it is also why this check exists — see Step 1.
3. Only if your hash matched, click **Run anyway**.

If the box instead says the app was blocked by **Smart App Control**, there is no per-app override.
Use a signed build once one exists, or install via the portable ZIP on a machine where Smart App
Control is off. Do not disable Smart App Control system-wide to work around it.

## Step 3 — avoid the Mark of the Web entirely (optional)

Windows tags browser downloads so that Explorer and SmartScreen treat them as coming from the
internet. If you would rather not deal with the dialog, unblock the ZIP before extracting:

```powershell
Unblock-File .\AerixLauncher-2.4.4-windows-portable.zip
```

Then extract it. Files extracted from an unblocked archive are not marked, and the launcher starts
without a prompt. This does not bypass any security check on the file itself — Step 1 does more than
this does — it only tells Windows you have already decided to trust this download.

---

## What these warnings do and do not tell you

**They do not tell you the file is malicious.** They tell you Windows has no history for it.

**They also do not tell you it is safe.** Only checking the hash and understanding where the file came
from does that. That is why Step 1 comes first and the click comes second.

If you want the technical detail behind why this build looks unfamiliar to scanners, and what was
audited, see [`SECURITY_ROUND4.md`](SECURITY_ROUND4.md) and
[`SECURITY_AUDIT_2.4.4.md`](SECURITY_AUDIT_2.4.4.md).

## Why this is not signed yet

Signing requires a code-signing certificate. Certificates that Windows trusts as a public identity
are issued only to a validated organisation or individual, and cost money — which this project does
not currently have. The build pipeline is already wired for it: when a certificate is configured, the
build signs the installer and the launcher, requests a trusted timestamp, and **fails if the signature
does not verify**. Until then it produces an unsigned build and says so in the build log, rather than
claiming otherwise.

Note that a certificate would not have prevented the dialog on this download either. Signed files
from a new publisher still warn until they accumulate download history; what signing changes is that
the dialog names a verified publisher instead of *Unknown publisher*, and that reputation carries
across future versions.

## What we will not ask you to do

We will not ask you to disable Microsoft Defender, add an antivirus exclusion, turn off SmartScreen,
or disable Smart App Control. If a future version of this page ever tells you to, it is not from us.

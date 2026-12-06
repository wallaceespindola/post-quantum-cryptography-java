# Getting this deck into Google Slides, Keynote and Speaker Deck

The deck is `post-quantum-cryptography-java.pptx` (22 slides, 16:9, with speaker notes), built from the Marp source `slides.md`.

## Step 0: Get the file

- From a clone: `docs/presentations/post-quantum-cryptography-java.pptx`.
- From GitHub without cloning: open [the file on GitHub](https://github.com/wallaceespindola/post-quantum-cryptography-java/blob/main/docs/presentations/post-quantum-cryptography-java.pptx) and click **Download raw file**.

## Option 1: Open it as a new Google Slides presentation

1. Go to [Google Slides](https://slides.google.com).
2. Click **Blank presentation**, then **File > Open** (or press Ctrl+O / Cmd+O).
3. Choose the **Upload** tab and drop `post-quantum-cryptography-java.pptx` in.
4. When it opens, use **File > Save as Google Slides** so you edit a native copy, not the PPTX.

## Option 2: Add the slides to a deck you already have

1. Open your existing presentation in Google Slides.
2. Go to **File > Import slides**.
3. Choose the **Upload** tab and select `post-quantum-cryptography-java.pptx`.
4. Pick **All** (or only the slides you want). Leave **Keep original theme** checked so the dark title slides and colors stay as designed.
5. Click **Import slides**. They're added after the slide you have selected.

## Option 3: Through Google Drive

1. Upload `post-quantum-cryptography-java.pptx` to [Google Drive](https://drive.google.com) (**New > File upload**).
2. Right-click the file and choose **Open with > Google Slides**.
3. Use **File > Save as Google Slides** to convert it.

## After importing

- Speaker notes come along: **View > Show speaker notes**.
- The deck uses only Arial and Courier New, so fonts don't get substituted.
- Diagrams are PNG images, so they look the same as in PowerPoint.
- Check the table slides (4, 5 and 9) once; row heights can shift slightly.

## Keynote

Open `post-quantum-cryptography-java.pptx` in Keynote (**File > Open**). Slides and speaker notes come through; the file was opened and exported
from Keynote to check it.

## Speaker Deck

Speaker Deck takes PDF only. Sign in at [speakerdeck.com](https://speakerdeck.com), click **New Deck** and upload
`post-quantum-cryptography-java.pdf` (22 slides, exported from `slides.md` with `make slides`). Upload fields:

- **Title:** Post-Quantum Cryptography in Java for Financial Institutions
- **Category:** Technology
- **Language:** English
- **Visibility:** Only me (switch to public after checking the preview)

**Description:**

```text
Banks, insurers and payment processors don't need a quantum computer to exist to have a quantum problem: traffic and backups recorded today can be decrypted later, and signatures that must hold for decades can be forged later. This talk looks at what Java 25 already does about it and what is still left to the bank.

It covers harvest now, decrypt later and Mosca's inequality with real bank data lifetimes, the final NIST standards (ML-KEM, ML-DSA, SLH-DSA) and the regulator timeline to 2035, then tested Java 25 code: ML-KEM in plain JCA, a hybrid X25519 + ML-KEM envelope with HKDF, ML-DSA signatures on ISO 20022 payment messages, hybrid TLS 1.3 that is on by default since the October 2026 JDK 25 patch, and a crypto inventory as the first migration step.

Code and examples: https://github.com/wallaceespindola/post-quantum-cryptography-java
```

## Marp alternative (HTML / PDF)

`slides.md` is a [Marp](https://marp.app) deck with speaker notes as HTML comments:

```bash
make slides   # PDF for Speaker Deck
make pptx     # editable PPTX (python-pptx, Arial and Courier New, real speaker notes)
npx @marp-team/marp-cli docs/presentations/slides.md --allow-local-files -o docs/presentations/slides.html </dev/null
```

`--allow-local-files` lets Marp embed the diagram PNGs. If Marp cannot find a browser, point it at Chrome with
`CHROME_PATH`.

## Diagrams

Sources live in `docs/presentations/diagrams/`, copied from the canonical ones in `docs/diagrams/`: `hndl-timeline`,
`migration-roadmap`, `hybrid-envelope`, `signature-sizes` and `bank-pqc-touchpoints`
(`.mmd` or `.puml` next to each PNG). `make diagrams` re-renders them all.

---

Author: Wallace Espindola, Solution Architect, <wallace.espindola@gmail.com><br>
LinkedIn: <https://www.linkedin.com/in/wallaceespindola/> | GitHub: <https://github.com/wallaceespindola/><br>
Repo: <https://github.com/wallaceespindola/post-quantum-cryptography-java>

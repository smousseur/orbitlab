# 🚀 OrbitLab

**A real-time 3D solar system explorer and space mission simulator.**

OrbitLab lets you fly through an accurate, living model of the solar system — and plan, optimize, and replay rocket missions from liftoff to Earth orbit or the Moon.

---

## ✨ What OrbitLab Does

OrbitLab is built around two core experiences:

| | |
|---|---|
| 🪐 **Explore the Solar System** | A real-time 3D model driven by actual ephemeris data |
| 🛸 **Simulate Space Missions** | Plan, optimize and watch launches to Earth orbit or the Moon |

---

## 🪐 3D Solar System Visualization

Fly through a physically accurate, animated solar system — for the sheer joy of it.

- **11 bodies** in 3D, at their real sizes: the Sun, the eight planets, Pluto and the Moon
- **Real motion**: positions and orbit paths come from actual ephemeris data
- **Real shadows**: solar eclipses on the Earth, Saturn's globe on its rings
- **Simulation clock** you can speed up, slow down, or rewind

> From Mercury's orbit to Pluto's, the view stays crisp at every zoom level, without floating-point artifacts.

| | |
|:---:|:---:|
| ![The solar system in the application: the orbits from Mercury to Jupiter, with the menus and the simulation clock](.github/screenshots/solar-system.png) | ![Saturn and its rings, darkened behind the globe by its shadow](.github/screenshots/saturn.jpg) |
| *The solar system, from Mercury to Jupiter* | *Saturn, its shadow across the rings* |
| ![The Earth during a total solar eclipse, the Moon's shadow over the south of the United States](.github/screenshots/eclipse.jpg) | ![The Moon almost whole, Mare Orientale near its centre, with a lunar orbiter in the foreground](.github/screenshots/moon.jpg) |
| *The total solar eclipse of 8 April 2024* | *The Moon from 8,600 km* |

---

## 🛸 Space Mission Simulation

Create a mission, compute its trajectory, then watch it fly.

- **Destinations**: Earth orbits from low to geostationary, lunar flyby, lunar orbit
- **Your choices**: launch site, orbit, date, launcher (Falcon Heavy or Ariane 64) and payload
- **Flight**: atmospheric drag, stage jettisoning, optional deorbiting
- **Replay**: live telemetry, and a timeline to jump to any phase
- **Effects**: exhaust plumes, reentry plasma, trajectory ribbons
- **Workspaces** to save your missions and reopen them

Trajectories are optimized on a **high-fidelity physics model**, Earth's oblateness included.

| | |
|:---:|:---:|
| ![The mission wizard, on its first of four steps, with the geostationary orbit chosen among the Earth orbits](.github/screenshots/mission-wizard.png) | ![The trajectory of that mission around the Earth: parking orbit, transfer, then geostationary orbit, with the telemetry and the mission timeline](.github/screenshots/geo-mission.png) |
| *Design a geostationary mission in the wizard…* | *…and get its trajectory* |
| ![A Falcon Heavy just after its two side boosters separated, the core still firing above the Earth at sunrise](.github/screenshots/booster-separation.jpg) | ![A lunar orbiter above the line between day and night on the Moon, craters in low light](.github/screenshots/moon-terminator.jpg) |
| *Booster separation, 81 km up* | *A lunar orbiter, 1,900 km above the Moon* |
| ![A Falcon Heavy core falling back through the atmosphere, wrapped in a violet and orange plasma sheath](.github/screenshots/reentry.jpg) | ![The same reentry in the application, with the menus, the telemetry panel, the mission timeline and the clock](.github/screenshots/reentry-telemetry.jpg) |
| *Core stage reentry* | *The same reentry, with the interface* |

---

## 🛠️ Getting Started

### ✅ Prerequisites

#### Running the released bundles (recommended)

| Requirement | Details |
|---|---|
| **OS** | Windows 10+, Linux x86_64 (glibc 2.31+), macOS 12+ on Apple silicon |
| **GPU** | **OpenGL 3.2 core profile** or newer, with up-to-date drivers |
| **Disk space** | **~7.6 GB in your user HOME** for the data, plus ~320 MB for the application |
| **RAM** | **4 GB minimum, 8 GB recommended** |
| **CPU** | 4 cores minimum; optimization scales with core count |
| **Network** | First launch only; the system proxy is used if one is configured |
| **Java** | **None**: a Java 21 runtime is included |

> ⚠️ **Software or remote OpenGL** (RDP, VNC, `llvmpipe`, VMs without GPU passthrough) will usually fail to start.

#### Building from sources

- **JDK 21+** — the Gradle toolchain targets Java 21
- **Gradle** — wrapper included, no installation needed

##### Dataset maintenance

The data downloaded at first launch is produced and published with Gradle tasks, for maintainers:

| Task | What it does |
|---|---|
| `./gradlew ephemerisGen` | Computes the ephemeris dataset into `~/.orbitlab/dataset/ephemeris` (about two hours) |
| `./gradlew orbitGen` | Computes the orbit paths into `~/.orbitlab/dataset/orbits`, from the ephemeris dataset |
| `./gradlew datasetPack -PdatasetTag=<tag>` | Prepares the files of a dataset release and writes the embedded manifest, `src/main/resources/dataset-manifest.json` |
| `./gradlew datasetVerify` | Downloads every file of the published dataset release and checks it against the embedded manifest |

> The generators write into the folder the application checks at start-up: a regenerated file whose
> size differs from the embedded manifest is replaced by the release's copy at the next launch.

---

### 🚀 Quick start (released bundle)

Grab the archive for your platform from the
**[Releases page](https://github.com/smousseur/orbitlab/releases/latest)**
(`orbitlab-vX.Y.Z-windows.zip`, `-linux.zip` or `-macos.zip`), extract it, then run `Orbitlab`:

| Platform | Executable |
|---|---|
| **Windows** | `Orbitlab\Orbitlab.exe` |
| **Linux** | `Orbitlab/bin/Orbitlab` |
| **macOS** | `Orbitlab.app/Contents/MacOS/Orbitlab` |

#### First launch

On first launch, OrbitLab downloads its data, about 7.6 GB, into `~/.orbitlab/dataset`: about 25 minutes
at 5 MB/s. An interrupted download **resumes** where it stopped, and later launches need no network.

The log is written to `~/.orbitlab/logs/orbitlab.log`.

<details>
<summary><b>macOS:</b> Gatekeeper blocks the launch (binaries are ad-hoc signed only)</summary>

```bash
xattr -dr com.apple.quarantine /path/to/Orbitlab.app
```

</details>

---

## 🏗️ Tech Stack

| Component | Library |
|---|---|
| 3D Rendering | JMonkeyEngine 3 |
| Orbital Mechanics | Orekit |
| GUI | Lemur |
| Logging | Log4j 2 |
| Testing | JUnit 5 |

---

## 🌍 Image Credits

The Earth's textures are made by `./gradlew earthTextures` from pictures of the [NASA Earth Observatory](https://earthobservatory.nasa.gov):

- **Ground** (Blue Marble Next Generation, August 2004) and **clouds** (Blue Marble, 2002): Reto Stöckli
- **City lights** (Black Marble, 2016): Joshua Stevens, using Suomi NPP VIIRS data from Miguel Román, NASA GSFC
- **Elevation**: Jesse Allen, using GEBCO data from the British Oceanographic Data Centre (BODC)

---

## 📄 License

OrbitLab is released under the [Apache License 2.0](LICENSE).

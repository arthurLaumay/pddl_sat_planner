import csv
import re
import subprocess
import time
from pathlib import Path
import matplotlib.pyplot as plt

# Racine du projet (portable quel que soit le répertoire de lancement)
ROOT = Path(__file__).resolve().parent
CP = f"{ROOT / 'classes'}:{ROOT / 'lib/*'}"
DOMAINS = ["blocksworld", "depots", "gripper", "logistics"]
TIMEOUT_SEC = 60  # Budget temps (en secondes) passé à chaque planificateur


def compile_java():
    """Compile toutes les sources Java du projet dans le dossier classes/."""
    classes_dir = ROOT / "classes"
    classes_dir.mkdir(exist_ok=True)
    java_files = [str(p) for p in (ROOT / "src").rglob("*.java")]
    cmd = ["javac", "-d", str(classes_dir), "-cp", str(ROOT / "lib/*"), *java_files]
    subprocess.run(cmd, check=True)


def parse_metrics(output: str):
    """Extrait le temps total (en s) et le makespan depuis la sortie console de PDDL4J."""
    # Gère la virgule décimale (locale FR) et le point (locale EN)
    time_match = re.findall(
        r"([0-9]+(?:[.,][0-9]+)?)\s*seconds\s+total\s+time",
        output,
        re.IGNORECASE,
    )
    runtime = float(time_match[-1].replace(",", ".")) if time_match else None

    # Compte les lignes d'actions du plan (ex. "00: (move ...)")
    action_lines = re.findall(r"^\s*\d+\s*:\s*\(.+\)", output, re.MULTILINE)
    makespan = len(action_lines) if action_lines else None
    return runtime, makespan


def run_planner(planner_class: str, domain_path: Path, problem_path: Path, extra_args=None):
    """Exécute un planificateur PDDL4J avec marge de timeout et retourne (runtime, makespan)."""
    args = [
        "java",
        "-cp",
        CP,
        planner_class,
        str(domain_path),
        str(problem_path),
        "-t",
        str(TIMEOUT_SEC),
    ]
    if extra_args:
        args.extend(extra_args)

    t0 = time.perf_counter()
    try:
        proc = subprocess.run(
            args,
            cwd=ROOT,
            capture_output=True,
            text=True,
            timeout=TIMEOUT_SEC + 15,  # Marge pour le démarrage JVM et l'instanciation
        )
        elapsed = time.perf_counter() - t0
        out = proc.stdout + "\n" + proc.stderr
        runtime, makespan = parse_metrics(out)
        if runtime is None:
            runtime = elapsed
        solved = makespan is not None and makespan > 0
        return (runtime if solved else None), (makespan if solved else None)
    except subprocess.TimeoutExpired:
        return None, None


def main():
    compile_java()
    rows = []

    # 1. Exécution comparative HSP vs SAT sur les 10 premiers problèmes de chaque domaine
    for domain in DOMAINS:
        domain_dir = ROOT / "benchmarks" / domain
        domain_file = domain_dir / "domain.pddl"
        problems = sorted(domain_dir.glob("p*.pddl"))[:10]

        for prob in problems:
            hsp_rt, hsp_ms = run_planner(
                "fr.uga.pddl4j.planners.statespace.HSP", domain_file, prob
            )
            sat_rt, sat_ms = run_planner(
                "fr.uga.pddl4j.examples.sat.SAT",
                domain_file,
                prob,
                extra_args=["--no-validation"],  # Évite l'erreur du binaire VAL Linux sur macOS
            )
            rows.append({
                "domain": domain,
                "problem": prob.stem,
                "hsp_runtime": hsp_rt,
                "sat_runtime": sat_rt,
                "hsp_makespan": hsp_ms,
                "sat_makespan": sat_ms,
            })
            print(
                f"{domain}/{prob.stem}: HSP=({hsp_rt}, {hsp_ms}) | SAT=({sat_rt}, {sat_ms})"
            )

    # 2. Export CSV des résultats bruts
    csv_path = ROOT / "results.csv"
    with csv_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(
            f,
            fieldnames=[
                "domain",
                "problem",
                "hsp_runtime",
                "sat_runtime",
                "hsp_makespan",
                "sat_makespan",
            ],
        )
        writer.writeheader()
        writer.writerows(rows)

    # 3. Génération des 8 graphiques (runtime + makespan par domaine)
    figs_dir = ROOT / "figures"
    figs_dir.mkdir(exist_ok=True)

    for domain in DOMAINS:
        d_rows = [r for r in rows if r["domain"] == domain]
        # Tri par difficulté croissante pour HSP (timeouts placés en fin)
        d_rows.sort(
            key=lambda r: r["hsp_runtime"] if r["hsp_runtime"] is not None else float("inf")
        )

        xs = [r["problem"] for r in d_rows]
        # Les timeouts (None) sont plafonnés à TIMEOUT_SEC pour rester lisibles sur la courbe
        hsp_rt = [
            r["hsp_runtime"] if r["hsp_runtime"] is not None else TIMEOUT_SEC for r in d_rows
        ]
        sat_rt = [
            r["sat_runtime"] if r["sat_runtime"] is not None else TIMEOUT_SEC for r in d_rows
        ]

        plt.figure(figsize=(10, 4.5))
        plt.plot(xs, hsp_rt, marker="o", label="HSP")
        plt.plot(xs, sat_rt, marker="s", label="SAT")
        plt.title(f"{domain} — Total runtime (s)")
        plt.xlabel("Problems (ordered by HSP difficulty)")
        plt.ylabel("Runtime (s)")
        plt.xticks(rotation=45, ha="right")
        plt.legend()
        plt.tight_layout()
        plt.savefig(figs_dir / f"{domain}_runtime.png", dpi=200)
        plt.close()

        hsp_ms = [r["hsp_makespan"] for r in d_rows]
        sat_ms = [r["sat_makespan"] for r in d_rows]

        plt.figure(figsize=(10, 4.5))
        plt.plot(xs, hsp_ms, marker="o", label="HSP")
        plt.plot(xs, sat_ms, marker="s", label="SAT")
        plt.title(f"{domain} — Makespan (plan length)")
        plt.xlabel("Problems (ordered by HSP difficulty)")
        plt.ylabel("Makespan")
        plt.xticks(rotation=45, ha="right")
        plt.legend()
        plt.tight_layout()
        plt.savefig(figs_dir / f"{domain}_makespan.png", dpi=200)
        plt.close()


if __name__ == "__main__":
    main()
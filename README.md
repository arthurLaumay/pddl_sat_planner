# pddl_sat_planner

Goal: complete all the methods of `SATEncoding.java` (choice of the SAT
variables, encoding of the problem into CNF, and construction of the plan from
the model returned by the solver).

## Source files (`src/fr/uga/pddl4j/examples/sat/`)

- `SAT.java`: the planner (main loop, call to SAT4J, plan validation with VAL).
  Nothing to modify.
- `Helpers.java`: how to access the fluents, actions, initial state and goal of
  a problem, and how to display them.

### Ajout / Modification :
- `SATEncoding.java`:
  - Numérotation des variables propositionnelles (fluents à $t \in [0, T]$ et actions à $t \in [0, T-1]$).
  - Encodage CNF : état initial, but, préconditions/effets des actions, frame axioms explicatifs et exclusion mutuelle par paires (1 action par étape).
  - Décodage du modèle SAT4J en `SequentialPlan`.
- `benchmark.py` : script Python qui compile le projet, lance **SAT** et **HSP** sur les 4 domaines (10 premiers problèmes par domaine), enregistre les métriques dans `results.csv` et génère les 8 graphiques dans `figures/`.
- `results.csv` & `figures/` : données brutes et courbes comparatives (temps d'exécution et makespan), triées par difficulté croissante pour HSP.
- `rapport_sat_planner.pdf` : rapport final avec les 8 figures et l'analyse comparative.

## Content

- `lib/pddl4j-4.0.0.jar`: PDDL parser / problem instantiation.
- `lib/org.ow2.sat4j.core-2.3.6.jar`: SAT solver (SAT4J).
- `VAL/Validate`: plan validator (Linux binary).
- `benchmarks/`: domains and problems.

## Compile

```bash
javac -d classes -cp "lib/*" src/fr/uga/pddl4j/examples/sat/*.java
```

## Run

```bash
java -cp "classes:lib/*" fr.uga.pddl4j.examples.sat.SAT benchmarks/gripper/domain.pddl benchmarks/gripper/p01.pddl -i
```

Options:

- `-i, --info`: display the fluents, actions, initial state and goal of the problem.
- `-t <seconds>`: timeout (default 600).
- `-V, --validator <path>`: path to VAL Validate (default `VAL/Validate`).
- `--no-validation`: do not check the plan with VAL.
- `-h`: help.

At the end, the plan found is checked with VAL: `VAL: the plan is VALID` or
`VAL: the plan is INVALID` (followed by the reason given by VAL).

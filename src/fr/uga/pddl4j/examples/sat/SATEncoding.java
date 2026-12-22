package fr.uga.pddl4j.examples.sat;

import fr.uga.pddl4j.plan.Plan;
import fr.uga.pddl4j.plan.SequentialPlan;
import fr.uga.pddl4j.problem.Problem;
import fr.uga.pddl4j.problem.operator.Action;
import fr.uga.pddl4j.problem.operator.Condition;
import fr.uga.pddl4j.problem.operator.Effect;
import org.sat4j.core.Vec;
import org.sat4j.core.VecInt;
import org.sat4j.specs.IVecInt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Encoding of a planning problem into a SAT formula (CNF), and decoding of a
 * model of this formula into a plan.
 */
public class SATEncoding {

    /**
     * The problem to encode.
     */
    private final Problem problem;

    /**
     * Number of fluents in the problem.
     */
    private final int nbFluents;

    /**
     * Number of actions in the problem.
     */
    private final int nbActions;

    /**
     * For each fluent index f, the list of action indices that add f (positive effect).
     */
    private final List<List<Integer>> adders;

    /**
     * For each fluent index f, the list of action indices that delete f (negative effect).
     */
    private final List<List<Integer>> deleters;

    /**
     * Creates the encoding of a problem.
     *
     * @param problem the problem to encode.
     */
    public SATEncoding(Problem problem) {
        this.problem = problem;
        this.nbFluents = problem.getFluents().size();
        List<Action> actions = problem.getActions();
        this.nbActions = actions.size();

        this.adders = new ArrayList<>(this.nbFluents);
        this.deleters = new ArrayList<>(this.nbFluents);
        for (int f = 0; f < this.nbFluents; f++) {
            this.adders.add(new ArrayList<>());
            this.deleters.add(new ArrayList<>());
        }

        for (int a = 0; a < this.nbActions; a++) {
            Effect eff = actions.get(a).getUnconditionalEffect();
            for (int f : Helpers.getFluentIndices(eff.getPositiveFluents())) {
                this.adders.get(f).add(a);
            }
            for (int f : Helpers.getFluentIndices(eff.getNegativeFluents())) {
                this.deleters.get(f).add(a);
            }
        }
    }

    // ==================================================================================
    // VARIABLES OF THE FORMULA
    // ==================================================================================

    private int fluentVarAt(int fluentIndex, int step) {
        return step * this.nbFluents + fluentIndex + 1;
    }

    private int actionVarAt(int actionIndex, int step, int sizePlan) {
        return (sizePlan + 1) * this.nbFluents + step * this.nbActions + actionIndex + 1;
    }

    /**
     * Returns the number of variables of the formula for a plan of maximum size
     * sizePlan (used to initialize the SAT solver).
     *
     * @param sizePlan the maximum size of the plan.
     * @return the number of variables.
     */
    public int getNumberOfVariables(int sizePlan) {
        return (sizePlan + 1) * this.nbFluents + sizePlan * this.nbActions;
    }

    // ==================================================================================
    // ENCODING
    // ==================================================================================

    /**
     * Encodes the initial state at step 0.
     */
    private void encodeInitialState(Vec<IVecInt> clauses) {
        for (int f : Helpers.getFluentIndices(this.problem.getInitialState().getPositiveFluents())) {
            clauses.push(new VecInt(new int[]{fluentVarAt(f, 0)}));
        }
        for (int f : Helpers.getFluentIndices(Helpers.getNegativeFluentsOfInitialState(this.problem))) {
            clauses.push(new VecInt(new int[]{-fluentVarAt(f, 0)}));
        }
    }

    /**
     * Encodes the goal at step sizePlan.
     */
    private void encodeGoal(int sizePlan, Vec<IVecInt> clauses) {
        Condition goal = this.problem.getGoal();
        for (int f : Helpers.getFluentIndices(goal.getPositiveFluents())) {
            clauses.push(new VecInt(new int[]{fluentVarAt(f, sizePlan)}));
        }
        for (int f : Helpers.getFluentIndices(goal.getNegativeFluents())) {
            clauses.push(new VecInt(new int[]{-fluentVarAt(f, sizePlan)}));
        }
    }

    /**
     * Encodes the actions: preconditions at t, positive and negative effects at t+1.
     */
    private void encodeActions(int sizePlan, Vec<IVecInt> clauses) {
        List<Action> actions = this.problem.getActions();
        for (int t = 0; t < sizePlan; t++) {
            for (int a = 0; a < this.nbActions; a++) {
                int aVar = actionVarAt(a, t, sizePlan);
                Action action = actions.get(a);

                Condition pre = action.getPrecondition();
                for (int p : Helpers.getFluentIndices(pre.getPositiveFluents())) {
                    clauses.push(new VecInt(new int[]{-aVar, fluentVarAt(p, t)}));
                }
                for (int p : Helpers.getFluentIndices(pre.getNegativeFluents())) {
                    clauses.push(new VecInt(new int[]{-aVar, -fluentVarAt(p, t)}));
                }

                Effect eff = action.getUnconditionalEffect();
                for (int e : Helpers.getFluentIndices(eff.getPositiveFluents())) {
                    clauses.push(new VecInt(new int[]{-aVar, fluentVarAt(e, t + 1)}));
                }
                for (int e : Helpers.getFluentIndices(eff.getNegativeFluents())) {
                    clauses.push(new VecInt(new int[]{-aVar, -fluentVarAt(e, t + 1)}));
                }
            }
        }
    }

    /**
     * Encodes the explanatory frame axioms between t and t+1.
     */
    private void encodeFrameAxioms(int sizePlan, Vec<IVecInt> clauses) {
        for (int t = 0; t < sizePlan; t++) {
            for (int f = 0; f < this.nbFluents; f++) {
                int fCurr = fluentVarAt(f, t);
                int fNext = fluentVarAt(f, t + 1);

                // ~f_t AND f_{t+1} -> OR_{a in adders(f)} a_t
                List<Integer> addActs = this.adders.get(f);
                int[] addClause = new int[2 + addActs.size()];
                addClause[0] = fCurr;
                addClause[1] = -fNext;
                for (int i = 0; i < addActs.size(); i++) {
                    addClause[2 + i] = actionVarAt(addActs.get(i), t, sizePlan);
                }
                clauses.push(new VecInt(addClause));

                // f_t AND ~f_{t+1} -> OR_{a in deleters(f)} a_t
                List<Integer> delActs = this.deleters.get(f);
                int[] delClause = new int[2 + delActs.size()];
                delClause[0] = -fCurr;
                delClause[1] = fNext;
                for (int i = 0; i < delActs.size(); i++) {
                    delClause[2 + i] = actionVarAt(delActs.get(i), t, sizePlan);
                }
                clauses.push(new VecInt(delClause));
            }
        }
    }

    /**
     * Encodes pairwise action mutexes (at most one action per time step).
     */
    private void encodeActionMutex(int sizePlan, Vec<IVecInt> clauses) {
        for (int t = 0; t < sizePlan; t++) {
            for (int a1 = 0; a1 < this.nbActions; a1++) {
                int v1 = actionVarAt(a1, t, sizePlan);
                for (int a2 = a1 + 1; a2 < this.nbActions; a2++) {
                    int v2 = actionVarAt(a2, t, sizePlan);
                    clauses.push(new VecInt(new int[]{-v1, -v2}));
                }
            }
        }
    }

    /**
     * Encodes the problem into a CNF formula.
     */
    public Vec<IVecInt> encode(int sizePlan) {
        Vec<IVecInt> clauses = new Vec<>();
        encodeInitialState(clauses);
        encodeGoal(sizePlan, clauses);
        encodeActions(sizePlan, clauses);
        encodeFrameAxioms(sizePlan, clauses);
        encodeActionMutex(sizePlan, clauses);
        return clauses;
    }

    // ==================================================================================
    // DECODING
    // ==================================================================================

    /**
     * Builds the plan from a model of the formula.
     */
    public Plan decode(int[] model, int sizePlan) {
        Plan plan = new SequentialPlan();
        if (model == null) {
            return plan;
        }

        Map<Integer, Boolean> assignment = new HashMap<>(model.length * 2);
        for (int lit : model) {
            if (lit != 0) {
                assignment.put(Math.abs(lit), lit > 0);
            }
        }

        List<Action> actions = this.problem.getActions();
        for (int t = 0; t < sizePlan; t++) {
            for (int a = 0; a < this.nbActions; a++) {
                int v = actionVarAt(a, t, sizePlan);
                if (Boolean.TRUE.equals(assignment.get(v))) {
                    plan.add(plan.size(), actions.get(a));
                }
            }
        }
        return plan;
    }
}
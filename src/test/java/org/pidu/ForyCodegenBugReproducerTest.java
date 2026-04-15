package org.pidu;

import org.apache.fory.Fory;
import org.apache.fory.ThreadSafeFory;
import org.apache.fory.config.Language;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Minimal reproducer for Apache Fory 0.16.0 codegen CompileException.
 * <p>
 * When a class contains {@code Map<PublicEnum, Map<String, PkgPrivateNode>>}
 * and the PkgPrivateNode class itself has fields referencing itself
 * (children Set, parents EnumMap) — the generated serializer codec emits
 * code with missing casts:
 * <ol>
 *   <li>For the parents Map keyed by pkg-private enum: casts key to raw {@code Enum}
 *       instead of the concrete enum type</li>
 *   <li>For the inner Map&lt;String, PkgPrivateNode&gt;: assigns {@code entry.getValue()}
 *       (Object) to PkgPrivateNode without a cast</li>
 * </ol>
 * Both result in {@code CompileException: Assignment conversion not possible}.
 * <p>
 * Works in Fory 0.11.1, broken in 0.16.0.
 */
class ForyCodegenBugReproducerTest {

    @Test
    void codegenFailsForNestedMapWithSelfReferencingNode() {
        ThreadSafeFory fury = Fory.builder()
                .withLanguage(Language.JAVA)
                .requireClassRegistration(false)
                .withRefTracking(true)
                .buildThreadSafeFory();

        ReproContainer container = new ReproContainer("v1");

        ReproNode parent = new ReproNode(ReproType.TYPE_A, "parent-1");
        ReproNode child1 = new ReproNode(ReproType.TYPE_B, "child-1");
        ReproNode child2 = new ReproNode(ReproType.TYPE_B, "child-2");
        parent.addChild(child1);
        child1.addParent(parent);
        parent.addChild(child2);
        child2.addParent(parent);

        container.nodes.computeIfAbsent(ReproType.TYPE_A, k -> new HashMap<>()).put("parent-1", parent);
        container.nodes.computeIfAbsent(ReproType.TYPE_B, k -> new HashMap<>()).put("child-1", child1);
        container.nodes.computeIfAbsent(ReproType.TYPE_B, k -> new HashMap<>()).put("child-2", child2);

        byte[] bytes = fury.serialize(container);
        fury.deserialize(bytes);
    }
}

// Package-private enum — triggers missing cast from raw Enum to ReproType
enum ReproType implements Serializable {
    TYPE_A, TYPE_B
}

// Package-private node with self-referencing fields (Set<ReproNode>, Map<ReproType, Set<ReproNode>>)
class ReproNode implements Serializable {
    final ReproType type;
    final String id;
    final Set<ReproNode> children = new HashSet<>();
    final Map<ReproType, Set<ReproNode>> parents = new EnumMap<>(ReproType.class);

    ReproNode(ReproType type, String id) {
        this.type = type;
        this.id = id;
    }

    void addChild(ReproNode child) {
        children.add(child);
    }

    void addParent(ReproNode parent) {
        parents.computeIfAbsent(parent.type, k -> new LinkedHashSet<>()).add(parent);
    }
}

// Container with Map<ReproType, Map<String, ReproNode>>
class ReproContainer implements Serializable {
    final Map<ReproType, Map<String, ReproNode>> nodes = new EnumMap<>(ReproType.class);
    final String version;

    ReproContainer(String version) {
        this.version = version;
    }
}

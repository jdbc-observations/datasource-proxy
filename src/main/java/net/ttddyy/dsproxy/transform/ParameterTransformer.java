package net.ttddyy.dsproxy.transform;

/**
 * @author Tadaya Tsuyukubo
 * @since 1.2
 */
public interface ParameterTransformer {

    /** Leaves the parameters unchanged. */
    ParameterTransformer DEFAULT = (replacer, transformInfo) -> {
    };

    void transformParameters(ParameterReplacer replacer, TransformInfo transformInfo);
}

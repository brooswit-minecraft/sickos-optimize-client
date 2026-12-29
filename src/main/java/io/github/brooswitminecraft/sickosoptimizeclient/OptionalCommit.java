package io.github.brooswitminecraft.sickosoptimizeclient;

import java.lang.reflect.Method;

/** The provider owns persistence. Older public optional APIs can only freeze in this session. */
final class OptionalCommit {
    static Method find(Class<?> type,String name,Class<?>...params){
        try { return type.getMethod(name,params); }
        catch(NoSuchMethodException unsupported){return null;}
    }
}

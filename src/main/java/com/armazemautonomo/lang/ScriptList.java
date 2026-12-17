package com.armazemautonomo.lang;

import java.util.ArrayList;
import java.util.List;

/**
 * Lista da linguagem dos robôs: mutável e passada por referência (como em Lua ou Python).
 * O tamanho é limitado por {@link Vm#MAX_LIST_SIZE}.
 */
public final class ScriptList {

    final ArrayList<Object> items;

    public ScriptList() {
        this.items = new ArrayList<>();
    }

    public ScriptList(List<?> values) {
        this.items = new ArrayList<>(values);
    }

    public int size() {
        return items.size();
    }

    public Object get(int index) {
        return items.get(index);
    }

    /** Cópia dos itens (somente leitura). */
    public List<Object> items() {
        return java.util.Collections.unmodifiableList(new ArrayList<>(items));
    }

    @Override
    public String toString() {
        return Vm.repr(this);
    }
}

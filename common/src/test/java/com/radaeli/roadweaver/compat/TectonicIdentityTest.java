package com.radaeli.roadweaver.compat;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TectonicIdentityTest {
    @Test void canonicalConfigIsIndependentOfObjectInsertionOrder() {
        var first = JsonParser.parseString("{\"terrain\":{\"min_y\":-64,\"max_y\":640},\"scale\":1.125}");
        var second = JsonParser.parseString("{\"scale\":1.125,\"terrain\":{\"max_y\":640,\"min_y\":-64}}");
        assertEquals(TectonicIdentity.canonicalize(first).toString(), TectonicIdentity.canonicalize(second).toString());
        var changed = JsonParser.parseString("{\"scale\":2,\"terrain\":{\"max_y\":640,\"min_y\":-64}}");
        assertNotEquals(TectonicIdentity.canonicalize(first).toString(), TectonicIdentity.canonicalize(changed).toString());
    }
}

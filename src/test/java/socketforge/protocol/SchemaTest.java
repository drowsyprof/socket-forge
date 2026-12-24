package socketforge.protocol;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaTest {
    /** The reference's examples are right, and use no field that isn't described. */
    @Test void everyExampleIsAsDescribed() {
        Schema s = Schema.get();
        s.examples().forEach((name, examples) -> {
            assertTrue(!examples.isEmpty(), name + " has no example");
            for (JsonObject e : examples) assertNull(name.startsWith("client.") ? s.client(e) : s.server(e), name + " " + e);
        });
    }

    private static Schema of(String message) {
        return Schema.of("test", TestServer.json("{'$defs':{'client.a':{'x-role':'player','x-answer':'done','type':'object','properties':" + message
            + ",'required':['type']},'server.b':{'type':'object','properties':{'type':{'const':'b'}}}}}"));
    }

    @Test void whatIsWrongIsNamedByItsPlace() {
        Schema s = of("{'type':{'const':'a'},'n':{'type':'integer','minimum':1,'maximum':3},'list':{'type':'array','maxItems':2,'items':{'type':'object','properties':{'name':{'type':'string','maxLength':3}},'required':['name']}}}");
        assertNull(s.client(TestServer.json("{'type':'a','n':2.0,'list':[{'name':'abc'}],'unknown':1}")), "a newer client's field is ignored");
        assertEquals("`n` must be at most 3.", problem(s, "{'type':'a','n':4}"));
        assertNotNull(problem(s, "{'type':'a','n':1.5}"));
        assertNotNull(problem(s, "{'type':'a','n':'2'}"));
        assertNotNull(problem(s, "{'type':'a','n':1e300}"));
        assertEquals("`list[1].name` is missing.", problem(s, "{'type':'a','list':[{'name':'a'},{}]}"));
        assertEquals("`list[0].name` is longer than 3 characters.", problem(s, "{'type':'a','list':[{'name':'abcd'}]}"));
        assertEquals("`list` must have at most 2 entries.", problem(s, "{'type':'a','list':[{'name':'a'},{'name':'a'},{'name':'a'}]}"));
        assertNotNull(s.server(TestServer.json("{'type':'b','unknown':1}")), "the server sends only what is described");
    }

    private static String problem(Schema s, String m) { return String.valueOf(s.client(TestServer.json(m))); }

    @Test void aRuleSchemaDoesntCheckIsRefused() {
        assertDoesNotThrow(() -> of("{'type':{'const':'a'}}"));
        assertThrows(IllegalStateException.class, () -> of("{'type':{'const':'a'},'n':{'type':'string','pattern':'x'}}"));
        assertThrows(IllegalStateException.class, () -> of("{'type':{'const':'a'},'n':{'$ref':'#/$defs/nowhere'}}"));
    }

    /** An act needs what its action does, and the complaint is about that action. */
    @Test void anActNeedsItsActionsFields() {
        assertNull(Schema.get().client(TestServer.json("{'type':'act','action':'concede'}")));
        assertEquals("`id` is missing.", problem(Schema.get(), "{'type':'act','action':'card'}"));
        assertEquals("`color` is missing.", problem(Schema.get(), "{'type':'act','action':'mana'}"));
        assertEquals("`phase` is missing.", problem(Schema.get(), "{'type':'act','action':'yield','until':'step','player':1}"));
        assertNotNull(problem(Schema.get(), "{'type':'act','action':'dance'}"));
    }
}

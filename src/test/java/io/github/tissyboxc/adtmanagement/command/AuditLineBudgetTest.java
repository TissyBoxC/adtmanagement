package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A tail must never flood chat. {@link CommandSupport#success} sends one header
 * line plus the body, so the body may contain at most 19 lines.
 */
final class AuditLineBudgetTest {
    private static final int MAX_RECORDS = 18;

    @Test
    void smallTailSendsHeaderPlusRecords() {
        assertEquals(6, AuditCommand.chatLines(5, MAX_RECORDS));
        assertEquals(1, AuditCommand.chatLines(0, MAX_RECORDS));
    }

    @Test
    void exactlyAtTheBudgetHasNoOmissionLine() {
        assertEquals(19, AuditCommand.chatLines(18, MAX_RECORDS));
    }

    @Test
    void largeTailIsCappedAtTwentyChatLines() {
        assertEquals(20, AuditCommand.chatLines(500, MAX_RECORDS));
        assertEquals(20, AuditCommand.chatLines(19, MAX_RECORDS));
    }

    @Test
    void bodyDropsRecordsAndAppendsOneOmissionLine() {
        List<String> records = records(500);

        List<String> body = AuditCommand.chatBody(records, MAX_RECORDS);

        assertEquals(19, body.size());
        assertEquals(records.get(0), body.get(0));
        assertEquals(records.get(17), body.get(17));
        assertTrue(body.get(18).contains("482"), "omission line should report the dropped count: " + body.get(18));
    }

    @Test
    void bodyIsUnchangedWithinBudget() {
        List<String> records = records(18);

        assertEquals(records, AuditCommand.chatBody(records, MAX_RECORDS));
    }

    private static List<String> records(int count) {
        List<String> values = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            values.add("record-" + index);
        }
        return values;
    }
}

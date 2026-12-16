package com.example.fileupload.storage;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FileIdsTest {

    @Test
    void newIdHasExpectedFormat() {
        String id = FileIds.newId(1_760_954_400_000L);
        assertTrue(id.matches("f_1760954400000_[0-9a-f]{6}"), id);
        assertTrue(FileIds.isValid(id));
    }

    @Test
    void idsWithSameMillisDiffer() {
        assertNotEquals(FileIds.newId(1_760_954_400_000L), FileIds.newId(1_760_954_400_000L));
    }

    @Test
    void rejectsMalformedIds() {
        assertFalse(FileIds.isValid(null));
        assertFalse(FileIds.isValid(""));
        assertFalse(FileIds.isValid("f_1760954400000_7FA3B1"));
        assertFalse(FileIds.isValid("f_176095440000_7fa3b1"));
        assertFalse(FileIds.isValid("f_1760954400000_7fa3b1.json"));
        assertFalse(FileIds.isValid("../f_1760954400000_7fa3b1"));
        assertFalse(FileIds.isValid("f_1760954400000_7fa3b1\n"));
        assertFalse(FileIds.isValid("f_١٧٦٠٩٥٤٤٠٠٠٠٠_7fa3b1"));
    }
}

package com.xuejitai.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GradeCsvServiceTest {

    @Test
    void cellsThatLookLikeFormulasAreNeutralised() {
        assertEquals("\"'=HYPERLINK(\"\"x\"\")\"", GradeCsvService.cell("=HYPERLINK(\"x\")"));
        assertEquals("'+1", GradeCsvService.cell("+1"));
        assertEquals("'-1", GradeCsvService.cell("-1"));
        assertEquals("'@cmd", GradeCsvService.cell("@cmd"));
        assertEquals("张三", GradeCsvService.cell("张三"));
    }

    @Test
    void commasAndQuotesAreEscapedAndParsedBack() {
        String cell = GradeCsvService.cell("王, \"小\"明");
        assertEquals("\"王, \"\"小\"\"明\"", cell);
        assertEquals(Arrays.asList("20230101", "王, \"小\"明", "88"),
                GradeCsvService.parseLine("20230101," + cell + ",88"));
    }

    @Test
    void trailingEmptyCellIsKept() {
        assertEquals(Arrays.asList("20230101", "张三", ""), GradeCsvService.parseLine("20230101,张三,"));
    }
}

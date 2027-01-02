package com.neolena.essenceindustry.wireless;

import java.util.List;

record WirelessView(String session, String network, String name, int color, boolean open, boolean admin,
                    long stored, long input, long output, int total, int page, String message,
                    List<Row> rows, List<Choice> choices, List<String> members, Row selected,
                    String owner, int charging, boolean canCharge, boolean manager, List<String> managers,
                    boolean controller, boolean storage, long bufferCapacity, int controllers, int storageBlocks) {
    record Row(String id, String label, String location, String faces, int priority, int limit, int redstone,
               long input, long output, String status, boolean editable, boolean collector) {}
    record Choice(String id, String name, int color) {}
}

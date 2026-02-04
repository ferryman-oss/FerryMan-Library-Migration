package com.ferryman.common.enums;

public enum ApiTypeEnum {
    CLASS("Class"),
    CONSTRUCTOR("Constructor"),
    METHOD("Method"),
    FIELD("Field");

    private final String typeName;

    ApiTypeEnum(String typeName) {
        this.typeName = typeName;
    }

    public String getTypeName() {
        return typeName;
    }
}

package com.ferryman.common.input;

import lombok.Data;

@Data
public class InputContext {
    private String projectPath;

    private InputProjectContext inputProjectContext;
}

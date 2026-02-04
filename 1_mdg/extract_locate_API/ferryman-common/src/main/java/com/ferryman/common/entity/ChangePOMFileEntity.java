package com.ferryman.common.entity;

import lombok.Getter;
import lombok.Setter;

import java.io.File;

@Getter
@Setter
public class ChangePOMFileEntity {
    private File changePOMFileDirectory;

    private File originalPOMFile;

    private File oldVersionPOMFile;

    private File newVersionPOMFile;

    private File bothVersionPOMFile;
}

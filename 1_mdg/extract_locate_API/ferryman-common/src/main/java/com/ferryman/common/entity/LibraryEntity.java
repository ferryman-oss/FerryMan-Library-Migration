package com.ferryman.common.entity;

import cn.hutool.core.annotation.Alias;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.Objects;

@Setter
@Getter
@Builder
public class LibraryEntity {

    @Alias("group_id")
    private String groupId;

    @Alias("artifact_id")
    private String artifactId;

    @Alias("version")
    private String version;

    public LibraryEntity() {

    }

    public LibraryEntity(String groupId, String artifactId, String version) {
        this.groupId = groupId;
        this.artifactId = artifactId;
        this.version = version;
    }

    public String getSignature() {
        return groupId + ":" + artifactId + ":" + version;
    }

    public String getShortSignature() {
        return groupId + ":" + artifactId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        LibraryEntity that = (LibraryEntity) o;

        if (!Objects.equals(groupId, that.groupId)) return false;
        if (!Objects.equals(artifactId, that.artifactId)) return false;
        return Objects.equals(version, that.version);
    }

    @Override
    public int hashCode() {
        int result = groupId != null ? groupId.hashCode() : 0;
        result = 31 * result + (artifactId != null ? artifactId.hashCode() : 0);
        result = 31 * result + (version != null ? version.hashCode() : 0);
        return result;
    }

    @Override
    public String toString() {
        return "LibraryEntity{" +
                "groupId='" + groupId + '\'' +
                ", artifactId='" + artifactId + '\'' +
                ", version='" + version + '\'' +
                '}';
    }
}

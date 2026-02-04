package com.ferryman.api.location.locator.api;

import cn.hutool.core.annotation.Alias;
import com.ferryman.common.entity.ApiSignature;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ApiCallSitePoint {
    @Alias("api_signature")
    private ApiSignature apiSignature;

    @Alias("line_number")
    private Integer lineNumber;

    public ApiCallSitePoint() {
    }

    public ApiCallSitePoint(ApiSignature apiSignature, Integer lineNumber) {
        this.apiSignature = apiSignature;
        this.lineNumber = lineNumber;
    }

    @Override
    public String toString() {
        String sb = "ApiCallSitePoint{" + "lineNumber=" + lineNumber +
                ", apiSignature=" + apiSignature +
                '}';
        return sb;
    }
}

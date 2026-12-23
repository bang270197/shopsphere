package com.shopsphere.common.mapping;

import org.mapstruct.Mapper;

/** Mapper thử nghiệm (chỉ có trong test) để chứng minh MapStruct chạy cùng Lombok với {@code componentModel=spring}. */
@Mapper
public interface SampleMapper {

    /** Nguồn mẫu. */
    record Source(String name, int age) {
    }

    /** Đích mẫu. */
    record Target(String name, int age) {
    }

    /** Ánh xạ nguồn sang đích. */
    Target toTarget(Source source);
}

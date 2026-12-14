package edu.platform.core.system;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
interface HealthMapper {
    @Select("SELECT 1")
    int ping();
}

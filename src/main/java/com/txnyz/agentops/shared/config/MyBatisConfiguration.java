package com.txnyz.agentops.shared.config;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackages = "com.txnyz.agentops", annotationClass = Mapper.class)
class MyBatisConfiguration {
}

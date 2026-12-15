package com.chwenio;

import cn.hutool.json.JSONUtil;
import com.chwenio.pojo.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

@SpringBootTest
class RedisStringTemplateTests {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void testUser() {
        //对象
       User user = new User("李四",52);
       //对象转换成字符串
        String jsonStr = JSONUtil.toJsonStr(user);
        //写入数据
        stringRedisTemplate.opsForValue().set("user:200",jsonStr);
        //获取数据
        String string = stringRedisTemplate.opsForValue().get("user:200");
        //字符串转换成对象
        User user1 = JSONUtil.toBean(string,User.class);
        System.out.println(user1.toString());
    }

}

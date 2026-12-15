package com.chwenio;

import com.chwenio.utils.JedisConnectionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Jedis;

public class jedisTest {
    private Jedis jedis;

    @BeforeEach
    void setUp(){
//        //建立连接
//        jedis = new Jedis("192.168.100.100",6379);
        jedis = JedisConnectionFactory.getJedis();
//        //设置密码
        jedis.auth("123456");
//        //选择库
        jedis.select(0);
    }


    @Test
    void testJedis(){
        String result = jedis.set("name", "张三");
        System.out.println(result);
        System.out.println("===================");
        System.out.println(jedis.get("name"));
    }

    @AfterEach
    void tearDown(){
        if(jedis != null){
            jedis.close();
        }
    }
}

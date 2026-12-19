package com.hmdp.utils;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.entity.Shop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static com.hmdp.utils.RedisConstants.*;

@Slf4j
@Component
public class CacheClient {

    private final StringRedisTemplate stringRedisTemplate;

    public CacheClient(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    //基础方法
    public void set(String key, Object value, Long time, TimeUnit unit) {
        String jsonStr = JSONUtil.toJsonStr(value);
        stringRedisTemplate.opsForValue().set(key, jsonStr, time, unit);
    }

    //解决缓存击穿
    public void setWithLogicalExpire(String key, Object value, Long time, TimeUnit unit) {
        //设置逻辑过期
        RedisData redisData = new RedisData();
        redisData.setData(value);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        //写入Redis
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }

    //解决缓存穿透
    public <R, ID> R queryWithPassThrough(String keyPrefix, ID id, Class<R> type, Function<ID, R> dbFallback, Long time, TimeUnit unit) {
        String key = keyPrefix + id;
        //从Redis查缓存
        String Json = stringRedisTemplate.opsForValue().get(key);
        //存在，直接返回
        if (StrUtil.isNotBlank(Json)) {
            return JSONUtil.toBean(Json, type);
        }
        //判断命中的是否为空值
        if (Json != null) {
            //返回错误信息
            return null;
        }
        //不存在，根据id查数据库
        R r = dbFallback.apply(id);
        //数据库不存在，返回错误
        if (r == null) {
            //将空置写入Redis
            stringRedisTemplate.opsForValue().set(key, "", CACHE_NULL_TTL, TimeUnit.MINUTES);
            return null;
        }
        //数据库存在，写入Redis
        this.set(key, r, time, unit);
        //返回
        return r;
    }

    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    public <R,ID> R queryWithLogicalExpire(String keyPrefix, ID id
            , Class<R> type
            , Function<ID,R> dbFallback
            , Long time, TimeUnit unit) {
        String key = keyPrefix + id;
        //从Redis查缓存
        String Json = stringRedisTemplate.opsForValue().get(key);
        //存在，直接返回
        if(StrUtil.isBlank(Json)){
            return null;
        }
        //命中，把JSON反序列化为对象
        RedisData redisData = JSONUtil.toBean(Json, RedisData.class);
        if (redisData == null || redisData.getData() == null || redisData.getExpireTime() == null) {
            return null;
        }
        R r = JSONUtil.toBean(JSONUtil.toJsonStr(redisData.getData()), type);
        LocalDateTime expireTime = redisData.getExpireTime();
        //判断是否过期，未过期， 直接返回
        if(expireTime.isAfter(LocalDateTime.now())){
            return r;
        }
        //过期，缓存重建
        //获取互斥锁，是否成功
        String lockKey = LOCK_SHOP_KEY+id;
        boolean isLock = tryLock(lockKey);
        if(isLock){
            //成功
            //再检查Redis缓存是否过期，进行DoubleCheck，存在的话就不用重建缓存
            String doubleCheckJson = stringRedisTemplate.opsForValue().get(key);
            if (StrUtil.isNotBlank(doubleCheckJson)) {
                RedisData doubleCheckData = JSONUtil.toBean(doubleCheckJson, RedisData.class);
                if (doubleCheckData.getExpireTime().isAfter(LocalDateTime.now())) {
                    // 关键：已经被别人重建好了，必须先释放锁，再返回最新数据
                    unLock(lockKey);
                    return JSONUtil.toBean((JSONObject) doubleCheckData.getData(), type);
                }
            }
            // 开启独立线程，缓存重建
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    //查询数据库
                    R r1 = dbFallback.apply(id);
                    //写入缓存
                    this.setWithLogicalExpire(key, r1, time, unit);
                }catch (Exception e){
                    throw  new RuntimeException(e);
                }
                finally {
                    //释放锁
                    unLock(lockKey);
                }
            });
        }
        //失败返回过期的商铺信息
        return r;
    }

    private boolean tryLock(String key){
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(flag);
    }

    private void unLock(String key){
        stringRedisTemplate.delete(key);
    }
}

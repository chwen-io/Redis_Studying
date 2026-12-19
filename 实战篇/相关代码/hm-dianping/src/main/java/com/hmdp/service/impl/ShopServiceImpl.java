package com.hmdp.service.impl;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.CacheClient;
import com.hmdp.utils.RedisData;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private CacheClient cacheClient;

    @Override
    public Result queryById(Long id) {
        //缓存穿透
        //Shop shop = queryWithPassThrough(id);

        //互斥锁解决缓存击穿
        //Shop shop = null;
        //try {
        //    shop = queryWithMutex(id);
        //} catch (InterruptedException e) {
        //    throw new RuntimeException(e);
        //}
        //if (shop == null) {
        //    return Result.fail("店铺不存在");
        //}
        //逻辑过期解决缓存击穿
        //Shop shop = queryWithLogicalExpire(id);

        Shop shop = cacheClient.queryWithPassThrough(CACHE_SHOP_KEY,id,
                Shop.class,
                id2 ->getById(id2),//这里可以写成方法引用 this::getById
                CACHE_SHOP_TTL,
                TimeUnit.MINUTES);

//        Shop shop = cacheClient.queryWithLogicalExpire(CACHE_SHOP_KEY,id
//                ,Shop.class
//                ,this::getById
//                ,CACHE_SHOP_TTL,TimeUnit.MINUTES);
        return Result.ok(shop);
    }

    public Shop queryWithMutex(Long id) throws InterruptedException {
        //从Redis查缓存
        String shopJson = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);
        //存在，直接返回
        if(StrUtil.isNotBlank(shopJson)){
            return JSONUtil.toBean(shopJson, Shop.class);
        }
        //判断命中的是否为空值
        if(shopJson!=null){
            //返回错误信息
            return null;
        }
        //实现缓存重建

        //获取互斥锁
        String lockKey = LOCK_SHOP_KEY+id;
        Shop shop;
        try {
            boolean isLock = tryLock(lockKey);

            //获取失败，休眠重试
            if(!isLock){
                Thread.sleep(50);
                return queryWithMutex(id);
            }
            //获取成功，继续检测Redis缓存是否存在，存在就不用建立缓存
            String doubleCheckJson = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);
            // 1. 缓存里有正常 JSON 数据 -> 直接返回
            if (StrUtil.isNotBlank(doubleCheckJson)) {
                return JSONUtil.toBean(doubleCheckJson, Shop.class);
            }
            // 2. 缓存里是 "" 或空白串（之前存的空值占位） -> 说明库里也没有，直接返回 null
            if (doubleCheckJson != null) {
                return null;
            }
            // 3. doubleCheckJson == null -> 缓存里啥也没有，继续往下查数据库、重建缓存
            //根据id查数据库
            shop = getById(id);
            //模拟重建的延时
            Thread.sleep(200);
            //数据库不存在，返回错误
            if(shop==null){
                //将空置写入Redis
                stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
                return null;
            }
            //数据库存在，写入Redis
            stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id,JSONUtil.toJsonStr(shop),CACHE_SHOP_TTL, TimeUnit.MINUTES);
        } finally {
            unLock(lockKey);
        }
        //释放互斥锁
        //返回
        return shop;
    }

    private boolean tryLock(String key){
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(flag);
    }

    private void unLock(String key){
        stringRedisTemplate.delete(key);
    }

    //逻辑过期相关
    private void saveShop2Redis(Long id,Long expireSeconds){
        //查询店铺数据
        Shop shop = getById(id);
        //封装逻辑过期时间
        RedisData redisData = new RedisData();
        redisData.setData(shop);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(expireSeconds));
        //写入Redis
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY+id,JSONUtil.toJsonStr(redisData));
    }

    //线程池
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    public Shop queryWithLogicalExpire(Long id){
        //从Redis查缓存
        String shopJson = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);
        //存在，直接返回
        if(StrUtil.isBlank(shopJson)){
            return null;
        }
        //命中，把JSON反序列化为对象
        RedisData redisData = JSONUtil.toBean(shopJson, RedisData.class);
        JSONObject data = (JSONObject) redisData.getData();
        Shop shop = JSONUtil.toBean(data, Shop.class);
        LocalDateTime expireTime = redisData.getExpireTime();
        //判断是否过期，未过期， 直接返回
        if(expireTime.isAfter(LocalDateTime.now())){
            return shop;
        }
        //过期，缓存重建
        //获取互斥锁，是否成功
        String lockKey = LOCK_SHOP_KEY+id;
        boolean isLock = tryLock(lockKey);
        if(isLock){
            //成功
            //再检查Redis缓存是否过期，进行DoubleCheck，存在的话就不用重建缓存
            String doubleCheckJson = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);
            if (StrUtil.isNotBlank(doubleCheckJson)) {
                RedisData doubleCheckData = JSONUtil.toBean(doubleCheckJson, RedisData.class);
                if (doubleCheckData.getExpireTime().isAfter(LocalDateTime.now())) {
                    // 关键：已经被别人重建好了，必须先释放锁，再返回最新数据
                    unLock(lockKey);
                    return JSONUtil.toBean((JSONObject) doubleCheckData.getData(), Shop.class);
                }
            }
            // 开启独立线程，缓存重建
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    saveShop2Redis(id, CACHE_SHOP_TTL);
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
        return shop;
    }

    //缓存穿透解决方法
    public Shop queryWithPassThrough(Long id){
        //从Redis查缓存
        String shopJson = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);
        //存在，直接返回
        if(StrUtil.isNotBlank(shopJson)){
            Shop shop = JSONUtil.toBean(shopJson, Shop.class);
            return shop;
        }
        //判断命中的是否为空值
        if(shopJson!=null){
            //返回错误信息
            return null;
        }
        //不存在，根据id查数据库
        Shop shop = getById(id);
        //数据库不存在，返回错误
        if(shop==null){
            //将空值写入Redis
            stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
            return null;
        }
        //数据库存在，写入Redis
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id,JSONUtil.toJsonStr(shop),CACHE_SHOP_TTL, TimeUnit.MINUTES);
        //返回
        return shop;
    }

    @Override
    @Transactional
    public Result update(Shop shop) {
        Long id = shop.getId();
        if(id==null){
            return Result.fail("店铺ID不能为空！");
        }
        //更新数据库
        updateById(shop);
        //更新缓存
        stringRedisTemplate.delete(CACHE_SHOP_KEY + id);
        return Result.ok();
    }
}

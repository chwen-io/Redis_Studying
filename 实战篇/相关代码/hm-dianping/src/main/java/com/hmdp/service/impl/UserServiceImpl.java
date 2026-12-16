package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RegexUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpSession;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;
import static com.hmdp.utils.SystemConstants.USER_NICK_NAME_PREFIX;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 发送短信验证码
     *
     * @param phone   手机号
     * @param session
     * @return
     */
    @Override
    public Result sendCode(String phone, HttpSession session) {
        //验证手机号
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("手机号格式错误");
        }
        //生成验证码
        String code = RandomUtil.randomNumbers(6);
        //保存验证码到redis
        stringRedisTemplate.opsForValue().set(LOGIN_CODE_KEY+phone,code,LOGIN_CODE_TTL, TimeUnit.MINUTES);
        //假装验证码发送成功
        log.debug("发送验证码成功："+code);
        //返回结果
        return Result.ok();

    }
//    session版
//    /**
//     * 发送短信验证码
//     *
//     * @param phone   手机号
//     * @param session
//     * @return
//     */
//    @Override
//    public Result sendCode(String phone, HttpSession session) {
//        //验证手机号
//        if (RegexUtils.isPhoneInvalid(phone)) {
//            return Result.fail("手机号格式错误");
//        }
//        //生成验证码
//        String code = RandomUtil.randomNumbers(6);
//        //保存验证码到session
//        session.setAttribute("code", code);
//        //假装验证码发送成功
//        log.debug("发送验证码成功："+code);
//        //返回结果
//        return Result.ok();
//
//    }

    /**
     * 登录功能
     *
     * @param loginForm 前端传来的用户登录信息JSON
     * @param session
     * @return
     */
    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        //校验手机号
        if (RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
            return Result.fail("手机号格式错误");
        }
        //校验验证码
        String cacheCode = stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY+loginForm.getPhone());
        String code = loginForm.getCode();
        //校验密码
        //暂无
        //不一致，报错
        if (cacheCode == null || !cacheCode.equals(code)) {
            return Result.fail("验证码错误！");
        }
        //根据手机号查询用户
        User user = query().eq("phone", loginForm.getPhone()).one();
        //用户是否存在
        if (user == null) {
            //创建用户
            user = createUserWithPhone(loginForm.getPhone());
        }
        //保存用户到redis中
        //生成token作为登录令牌
        String token = UUID.randomUUID().toString(true);
        //将user对象转换为Hash存储
        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO,new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldname,fieldvalue)->fieldvalue.toString()));
        //存储
        stringRedisTemplate.opsForHash().putAll(LOGIN_USER_KEY+token,userMap);
        //设置token有效值
        stringRedisTemplate.expire(LOGIN_USER_KEY+token,LOGIN_USER_TTL,TimeUnit.SECONDS);
        return Result.ok(token);
    }
//    session版
//    /**
//     * 登录功能
//     *
//     * @param loginForm 前端传来的用户登录信息JSON
//     * @param session
//     * @return
//     */
//    @Override
//    public Result login(LoginFormDTO loginForm, HttpSession session) {
//        //校验手机号
//        if (RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
//            return Result.fail("手机号格式错误");
//        }
//        //校验验证码
//        Object cacheCode = session.getAttribute("code");
//        String code = loginForm.getCode();
//        //校验密码
//        //暂无
//        //不一致，报错
//        if (cacheCode == null || !cacheCode.toString().equals(code)) {
//            return Result.fail("验证码错误！");
//        }
//        //根据手机号查询用户
//        User user = query().eq("phone", loginForm.getPhone()).one();
//        //用户是否存在
//        if (user == null) {
//            //创建用户
//            user = createUserWithPhone(loginForm.getPhone());
//        }
//        //保存用户到session中
//        session.setAttribute("user", BeanUtil.copyProperties(user, UserDTO.class));
//        return Result.ok();
//    }
    private User createUserWithPhone(String phone) {
        User user = new User();
        user.setPhone(phone);
        user.setNickName(USER_NICK_NAME_PREFIX + RandomUtil.randomString(10));
        //保存用户
        save(user);
        return user;
    }
}

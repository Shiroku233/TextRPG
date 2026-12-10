package com.textrpg.core.component;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 世界里的一个实体：id + 名字 + 原型 + 一堆属性。
 * <p>
 * 它只是数据载体：不认识世界，不认识规则，也不管自己在哪里。
 * 位置存在 {@code World} 上，改动经 {@code Applicator} —— 这些约定让
 * "谁改了什么"始终有唯一入口。
 */
public class Entity
{
    private final int id;
    private String name;
    private final String prototype;
    private final Map<String,Object> attrs=new HashMap<>();

    public Entity(int id,String name,String prototype)
    {
        this.id=id;
        this.name=name;            //显示名，形如"木棍#5"
        this.prototype=prototype;  //原型键，如 stick / goblin，表示"这是哪一类东西"
    }
    public int id(){return this.id;}
    public String name(){return this.name;}
    public String prototype(){return this.prototype;}

    /**
     * 改名。**只由 World.rename 调用** —— 名字的格式（基础名#id）由世界维护，
     * 直接调用会破坏"名字里带 id"这条约定。
     */
    public void setName(String name){ this.name=name; }

    /**
     * 属性的只读快照，供复制与调试。
     * <p>
     * 用 unmodifiableMap 而不是 Map.copyOf：后者遇到 null 值会抛 NPE，
     * 而 setAttr 是允许存 null 的（"没有值"和"值为零"不同）。
     */
    public Map<String,Object> attrs(){
        return Collections.unmodifiableMap(new LinkedHashMap<>(attrs));
    }

    /** 删属性。状态到期时用它把标记和到期时间一起清掉。 */
    public void removeAttr(String key){ attrs.remove(key); }

    //获取属性
    public Object attr(String key){return attrs.get(key);}

    /**
     * 通用取值，返回类型由调用处推断。
     * <p>
     * ⚠️ 数值请写成 {@code attr(key, 0.0)}。
     * 本类的数值一律以 Double 存储（由下面的 setAttr 重载保证），
     * 若某处绕过重载存入了 Integer，这里会在运行时抛 ClassCastException。
     */
    @SuppressWarnings("unchecked")
    public <T> T attr(String key,T def)
    {
        if(attrs.containsKey(key))
            return (T) attrs.get(key);
        return def;
    }

    // ---------------- 写入 ----------------
    // 三个重载的作用：让"数值一律存成 Double"由编译器保证，而不是靠人记约定。
    //   setAttr(key, 10)       → int 先加宽为 double（基本类型加宽优先于装箱），走 double 版本
    //   setAttr(key, someInt)  → Integer 是 Number，走 Number 版本，归一化为 double
    //   setAttr(key, "文本")   → 走 Object 版本，原样存储
    // 结果是：除非调用方显式传入 Object，attrs 里的数值只会是 Double，
    // 读取处写成 attr(key, 0.0) 就不会遇到类型转换问题。

    /** 非数值属性：字符串、布尔、之后的实体引用等。原样存储。 */
    public void setAttr(String key,Object value){attrs.put(key,value);}

    /**
     * 数值属性入口：数值字面量（int / long / float / double）默认走这里。
     * 存为 double，保证读取时类型统一。
     */
    public void setAttr(String key,double value){attrs.put(key,value);}

    /**
     * 数值属性入口：接收 Integer / Long / Float 等包装类型，统一归一化为 double。
     * <p>
     * 之所以需要这个重载：只写 {@code setAttr(String,double)} 的话，
     * 传入 Integer 变量时会退到 Object 版本，把 Integer 原样塞进 attrs，
     * 读取处再按 Double 取就会炸。这里统一转掉，堵住这条路。
     * <p>
     * 注意两点：
     * <p>1. null 原样存为 null，不静默变成 0.0——"没有值"和"值为零"语义不同，交给调用方判断。
     * <p>2. Float / 超大 Long 转 double 可能有精度损失；本引擎的数值量级用不到那么细。
     */
    public void setAttr(String key,Number value){
        attrs.put(key, value==null ? null : value.doubleValue());
    }

    public boolean hasAttr(String key){return attrs.containsKey(key);}
}

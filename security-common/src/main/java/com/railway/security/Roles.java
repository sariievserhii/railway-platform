package com.railway.security;

/** Application roles carried in the JWT {@code roles} claim (without the {@code ROLE_} prefix). */
public final class Roles {

    /** full access */
    public static final String ADMIN = "ADMIN";
    /** manages the network: stations and lines */
    public static final String OPERATOR = "OPERATOR";
    /** manages trains and drives trips */
    public static final String DISPATCHER = "DISPATCHER";
    /** read only */
    public static final String VIEWER = "VIEWER";

    private Roles() {
    }
}

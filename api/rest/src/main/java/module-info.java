module ro.vspac.rest {
  requires ro.vspac.domain;
  requires static lombok;
  requires ro.vspac.persistence;
  requires org.mapstruct;
  requires spring.beans;
  requires spring.boot;
  requires spring.boot.autoconfigure;
  requires spring.context;
  requires spring.core;
  requires spring.web;
  requires spring.webmvc;
  requires org.slf4j;

  exports ro.vspac.rest.config;

  opens ro.vspac.rest;
  opens ro.vspac.rest.config to
      spring.beans,
      spring.context,
      spring.core;
}

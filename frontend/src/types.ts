export type Role='desk'|'admin'|'care'|'elder'|'family'
export const roleTitles:Record<Role,string> = {desk:'前台',care:'护理员',admin:'院方管理员',family:'家属',elder:'长者'}
export interface Me { testMode:boolean; id:number; username:string; name:string; role:Role; siteId:number; siteName:string; supervisor:boolean; phone:string }
export type Scope = 'PROFILE'|'CARE'
export interface Invite {username:string;code:string;expiresAt:string}
export interface ManagedAccount {id:number;username:string;name:string;role:Role;active:boolean;activated:boolean;supervisor:boolean;lastLoginAt?:string;personId?:number;assigned:number}
export interface LinkedAccount {resetPending:boolean;id:number;username:string;name:string;active:boolean;activated:boolean;kinship?:string;scope?:Scope}
export interface AccessInfo {elder?:LinkedAccount;families:LinkedAccount[]}
export interface ResidentOption {stayId:number;name:string;kinship:string;scope:Scope}
export interface Grant {accountId:number;name:string;kinship:string;scope:Scope}
export type TestAccount = Pick<Me,'username'|'name'|'role'|'siteName'|'supervisor'> & {id:number;links:{personId:number;name:string;bed?:string;scope?:Scope}[]}
export interface Staff { activated:boolean; id:number; name:string; role:Role; active:boolean }
export interface Bed { id:number; floor:number; room:string; label:string; state:'FREE'|'OCCUPIED'; stayId?:number; personId?:number; personName?:string }
export interface Stay { id:number; personId:number; name:string; age:number; gender:string; level:string; bedId:number; bed:string; nurseId:number; nurse:string; admittedAt:string; documentNo?:string; contactName?:string; contactPhone?:string; movedOutOn?:string; dischargedAt?:string; admittedBy:string; dischargedBy?:string; familyName?:string; shared:boolean; todayCount:number }
export interface Care { id:number; stayId:number; personId:number; name:string; bed:string; kind:string; happenedAt:string; recordedAt:string; summary:string; author:string; authorId?:number; internalNote?:string; revision:number; pending:boolean; canReview?:boolean; canReport?:boolean; issue?:string; reason?:string }
export interface Change { issue?:string; summary:string; happenedAt:string; kind:string; reason:string; changedAt:string; by:string; internalNote:string }
export type Profile=Pick<Stay,'id'|'personId'|'name'|'age'|'gender'|'bed'|'nurse'|'admittedAt'|'familyName'|'shared'>
export type Summary=Pick<Care,'id'|'kind'|'happenedAt'|'recordedAt'|'summary'|'pending'>
export interface Home { stay:Profile|null; records:Summary[]; residents:ResidentOption[]; grants:Grant[]; scope?:Scope }
export interface Audit { id:number; actor:string; action:string; detail:string; createdAt:string }
export interface CareOverview { today:string; days:{date:string; count:number}[]; pending:number }

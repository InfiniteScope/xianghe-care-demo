export type Role='desk'|'admin'|'care'|'elder'|'family'
export const roleTitles:Record<Role,string> = {desk:'前台',care:'护理员',admin:'院方管理员',family:'家属',elder:'长者'}
export interface Me { testMode:boolean; id:number; username:string; name:string; role:Role; siteId:number; siteName:string; supervisor:boolean; phone:string }
export type Scope = 'PROFILE'|'CARE'
export interface Invite {username:string;code:string;expiresAt:string}
export interface ManagedAccount {id:number;username:string;name:string;role:Role;active:boolean;activated:boolean;supervisor:boolean;lastLoginAt?:string;personId?:number;assigned:number}
export interface LinkedAccount {accessVersion?:number;resetPending:boolean;id:number;username:string;name:string;active:boolean;activated:boolean;kinship?:string;scope?:Scope;firstInviteIssued?:boolean;firstInviteExpired?:boolean}
export interface AccessInfo {elder?:LinkedAccount;families:LinkedAccount[]}
export interface ResidentOption {stayId:number;name:string;kinship:string;scope:Scope}
export interface Grant {accountId:number;name:string;kinship:string;scope:Scope}
export type TestAccount = Pick<Me,'username'|'name'|'role'|'siteName'|'supervisor'> & {id:number;links:{personId:number;name:string;bed?:string;scope?:Scope}[]}
export interface Staff { activated:boolean; id:number; name:string; role:Role; active:boolean }
export interface Bed { id:number; floor:number; room:string; label:string; state:'FREE'|'OCCUPIED'; away?:boolean; stayId?:number; personId?:number; personName?:string }
export interface Stay { id:number; personId:number; name:string; age:number; gender:string; level:string; bedId:number; bed:string; nurseId:number; nurse:string; admittedAt:string; documentNo?:string; contactName?:string; contactPhone?:string; movedOutOn?:string; dischargedAt?:string; admittedBy:string; dischargedBy?:string; familyName?:string; shared:boolean; todayCount:number; elderAccountStatus?:'NONE'|'UNISSUED'|'PENDING'|'EXPIRED'|'ACTIVE'|'RESET'|'DISABLED' }
export interface Care { id:number; stayId:number; personId:number; name:string; bed:string; kind:string; happenedAt:string; recordedAt:string; summary:string; author:string; authorId?:number; internalNote?:string; revision:number; pending:boolean; canReview?:boolean; canReport?:boolean; issue?:string; reason?:string }
export interface Change { issue?:string; summary:string; happenedAt:string; kind:string; reason:string; changedAt:string; by:string; internalNote:string }
export type Profile=Pick<Stay,'id'|'personId'|'name'|'age'|'gender'|'bed'|'nurse'|'admittedAt'|'familyName'|'shared'>
export type Summary=Pick<Care,'id'|'kind'|'happenedAt'|'recordedAt'|'summary'|'pending'>
export interface Home { stay:Profile|null; records:Summary[]; residents:ResidentOption[]; grants:Grant[]; scope?:Scope }
export interface Audit { id:number; actor:string; action:string; detail:string; createdAt:string }
export interface CareOverview { today:string; days:{date:string; count:number}[]; pending:number }
export interface OutingResident {stayId:number;name:string;bed:string}
export interface Outing extends OutingResident {
  id:number; reason:string; companion:string; plannedAt:string; expectedAt:string; leftAt?:string; returnedAt?:string
  state:'PENDING'|'APPROVED'|'REJECTED'|'AWAY'|'RETURNED'|'CANCELLED'; note?:string
}
export interface OutingBoard {now:string;residents:OutingResident[];outings:Outing[]}
export type MealSlot='BREAKFAST'|'LUNCH'|'DINNER'
export type MealChoice='FIRST'|'SECOND'
export interface ResidentPreference {
  stayId:number;favorites:string;avoidances:string;interests:string;habits:string;revision:number;updatedAt?:string
}
export interface MealMenu {
  id:number;date:string;slot:MealSlot;first:string;second:string;closed:boolean;sample:boolean;replaceable?:boolean;firstCount?:number;secondCount?:number
}
export interface MealBoard {
  today:string;now:string;residents:OutingResident[];menus:MealMenu[]
  orders:{stayId:number;menuId:number;choice:MealChoice}[]
}
export interface CarePlan {
  code:string;name:string;description:string;services:string[];days:number;priceFen:number
}
export type PlanAction='START'|'RENEW'|'SWITCH'
export interface CarePeriod {
  id:number;code:string;name:string;startOn:string;endOn:string;createdAt:string;priceFen?:number;action:PlanAction
}
export interface PlanResident { stayId:number;name:string;bed:string;periods:CarePeriod[] }
export interface PlanBoard { today:string;plans:CarePlan[];residents:PlanResident[] }
